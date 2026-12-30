package com.piyushdoorwar.ahaarly.ui.settings

import kotlinx.coroutines.Job
import com.piyushdoorwar.ahaarly.data.goal.BodyReadings
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.data.catalog.CatalogDraftWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfileAction(val busy: Boolean = false, val error: String? = null, val pending: String? = null)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    val gateway = container.health
    val settings = container.settings.values.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val usage = container.database.dayDao().observeUsage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _credits = MutableStateFlow(CreditsLoadState())
    val credits = combine(settings, _credits) { prefs, state ->
        state.forScope(prefs?.creditsScope, prefs?.cachedCredits, prefs?.cachedCreditsAt)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, CreditsLoadState())
    private val _voucherRedemption = MutableStateFlow(VoucherRedemptionState())
    val voucherRedemption = _voucherRedemption.asStateFlow()
    private var creditsRefreshRequestId = 0L
    private val _permissions = MutableStateFlow<Set<String>>(emptySet())
    val permissions = _permissions.asStateFlow()
    private val _profileAction = MutableStateFlow(ProfileAction())
    val profileAction = _profileAction.asStateFlow()
    private val _usageClear = MutableStateFlow(UsageClearFeedback())
    val usageClear = _usageClear.asStateFlow()
    private val _preferenceWrites = MutableStateFlow(PreferenceWriteFeedback())
    val preferenceWrites = _preferenceWrites.asStateFlow()
    private val preferenceRetries = mutableMapOf<PreferenceKey, suspend (() -> Unit) -> Unit>()

    /** ST-28 */
    val photoDeletions get() = container.photos.deletions
    private fun today() = com.piyushdoorwar.ahaarly.core.time.DayBoundary.dayOf(java.time.Instant.now(), java.time.ZoneId.systemDefault())
    internal suspend fun keptPhotos(): KeptPhotos {
        val usage = container.photos.usage()
        return KeptPhotos(usage.count, usage.bytes, container.photos.olderThan(today(), WEEK_DAYS))
    }
    /** Every kept photo, or those older than [days] days. */
    internal fun deletePhotos(days: Int?) {
        viewModelScope.launch {
            val gone = container.photos.deleteKept(today(), days)
            container.messages.show(if (gone > 0) "Deleted ${photoCount(gone)}" else "Couldn't delete the photos. Try again.")
        }
    }

    init {
        viewModelScope.launch { container.settings.initializeDashboard() }
        viewModelScope.launch {
            var previous: com.piyushdoorwar.ahaarly.core.credits.CreditsCacheScope? = null
            settings.collect { prefs ->
                if (prefs?.creditsScope != previous) {
                    _voucherRedemption.value = VoucherRedemptionState()
                    previous = prefs?.creditsScope
                }
            }
        }
        viewModelScope.launch {
            @OptIn(FlowPreview::class)
            container.creditsRefreshRequests.debounce(500).collect { refreshCredits(force = true) }
        }
    }

    fun refreshPermissions() {
        viewModelScope.launch {
            try {
                _permissions.value = gateway.grantedPermissions()
                if (_permissions.value.isNotEmpty()) container.telemetry.recordOnboarding("hc_permission_granted")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _permissions.value = emptySet()
            }
        }
    }

    fun refreshCredits(force: Boolean = false) {
        startCreditsRefresh(force)
    }

    /**
     * BL-12, BL-18: the Buy credits page refreshes the summary when it opens and needs to know
     * whether that worked: the refreshed summary, or null when the refresh failed.
     */
    suspend fun refreshCreditsForPurchase(): com.piyushdoorwar.ahaarly.core.credits.CreditsSummary? {
        startCreditsRefresh(force = true)?.join()
        // A newer refresh may have taken over; its answer counts.
        val state = _credits.first { !it.loading }
        return state.summary?.takeIf { state.error == null }
    }

    /** BL-14: the purchase's Terms acceptance was recorded; the page stops asking before the refresh lands. */
    fun markCreditsTermsAccepted(version: String) {
        _credits.value = _credits.value.copy(
            summary = _credits.value.summary?.copy(currentTermsVersion = version, termsAccepted = true),
        )
        refreshCredits(force = true)
    }

    /** QR-13 */
    private val creditsPace = com.piyushdoorwar.ahaarly.core.time.RefreshPace()

    private fun startCreditsRefresh(force: Boolean): kotlinx.coroutines.Job? {
        if (credits.value.loading && !force) return null
        val requestId = ++creditsRefreshRequestId
        return viewModelScope.launch {
            var sessionToken: String? = null
            var accountId: String? = null
            try {
                val account = container.settings.values.first().account ?: return@launch
                accountId = account.id
                val scope = container.settings.prepareCreditsScope(account.id) ?: return@launch
                val prefs = container.settings.values.first()
                if (prefs.creditsScope != scope || requestId != creditsRefreshRequestId) return@launch
                if (!force && !creditsPace.due(account.id)) return@launch
                _credits.value = _credits.value.forScope(scope, prefs.cachedCredits, prefs.cachedCreditsAt).refreshing()
                val session = container.sessions.useSaved()
                sessionToken = session
                if (session.isNullOrBlank()) {
                    if (requestId == creditsRefreshRequestId) {
                        _credits.value = _credits.value.failed("Sign in again to view credits.")
                    }
                    return@launch
                }
                val summary = container.authClient.fetchCreditsSummary(session)
                if (requestId != creditsRefreshRequestId || container.settings.values.first().creditsScope != scope) return@launch
                creditsPace.answered(account.id)
                _credits.value = _credits.value.loaded(summary, System.currentTimeMillis())
                try {
                    container.settings.rememberCredits(scope, summary)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A local cache write must not turn a valid server answer into a failure.
                }
                if (container.settings.values.first().creditsScope == scope) reconcileUsageCredits(summary.recentRequests)
                // BL-19: the start sync runs after the first summary answer of a signed-in account.
                container.syncPlayPurchasesAtStart()
            } catch (e: CancellationException) {
                throw e
            } catch (e: com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient.AuthHttpException) {
                accountId?.let(creditsPace::failed)
                sessionToken?.let { container.reportUnauthorizedSession(e.statusCode, it) }
                if (requestId == creditsRefreshRequestId) {
                    _credits.value = _credits.value.failed(creditsLoadError(e.statusCode))
                }
                // BL-19: ... or after its first failure.
                if (!sessionToken.isNullOrBlank()) container.syncPlayPurchasesAtStart()
            } catch (_: Exception) {
                accountId?.let(creditsPace::failed)
                if (requestId == creditsRefreshRequestId) _credits.value = _credits.value.failed(creditsLoadError(null))
                if (!sessionToken.isNullOrBlank()) container.syncPlayPurchasesAtStart()
            }
        }
    }

    /** BL-19: the Credits and Buy credits pages came to the foreground. */
    fun syncPlayPurchases() = container.syncPlayPurchases()

    /** BL-01, BL-11: true only in the Play build. */
    val billingSupported: Boolean get() = container.billing.supported

    private suspend fun reconcileUsageCredits(recentRequests: List<com.piyushdoorwar.ahaarly.core.credits.RecentCreditRequest>) {
        if (recentRequests.isEmpty()) return
        try {
            val dao = container.database.dayDao()
            recentRequests.forEach { request ->
                val anthropicId = request.anthropicRequestId?.takeIf { it.isNotBlank() } ?: return@forEach
                dao.updateUsageCredits(anthropicId, request.chargedMicro)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep credits summary visible even if local usage reconciliation fails.
        }
    }

    fun clearVoucherRedemption() {
        if (!_voucherRedemption.value.submitting) _voucherRedemption.value = VoucherRedemptionState()
    }

    /** UC-34: Redeem voucher outside Credits opens the soonest waiting voucher, else code entry. */
    fun openRedeemVoucher() {
        val waiting = credits.value.summary?.waitingVouchers?.firstOrNull()
        // HA-48: this opens the page only; nothing is redeemed until Redeem is tapped there.
        if (waiting == null) clearVoucherRedemption()
        else if (!_voucherRedemption.value.submitting) _voucherRedemption.value = VoucherRedemptionState().forVoucher(waiting)
    }

    fun updateVoucherCode(code: String) {
        _voucherRedemption.value = _voucherRedemption.value.withCode(code)
    }

    /**
     * HA-48: Redeem on a waiting voucher opens its page. When the account has already accepted the
     * current Terms the tap is the redemption, so it starts at once; otherwise the page asks first.
     */
    fun selectWaitingVoucher(voucher: com.piyushdoorwar.ahaarly.core.credits.WaitingVoucher) {
        if (_voucherRedemption.value.submitting) return
        _voucherRedemption.value = VoucherRedemptionState().forVoucher(voucher)
        if (credits.value.summary?.termsAccepted == true) redeemVoucher(acceptedTermsVersion = null)
    }

    fun redeemVoucher(acceptedTermsVersion: String?) {
        val currentRedemption = _voucherRedemption.value
        val code = currentRedemption.code
        val waiting = currentRedemption.voucher
        if (currentRedemption.submitting || currentRedemption.receipt != null) return
        if (waiting == null && code.isBlank()) {
            _voucherRedemption.value = currentRedemption.failed("Enter a voucher code.")
            return
        }
        val scope = settings.value?.creditsScope ?: return
        _voucherRedemption.value = currentRedemption.started()
        viewModelScope.launch {
            var sessionToken: String? = null
            try {
                val session = container.sessions.useSaved()
                sessionToken = session
                if (session.isNullOrBlank()) {
                    _voucherRedemption.value = _voucherRedemption.value.failed("Sign in again to redeem a voucher.")
                    return@launch
                }
                val receipt = container.authClient.redeemVoucher(
                    session, code, acceptedTermsVersion, currentRedemption.requestId, voucherId = waiting?.id,
                    integrity = container.integrity.gate)
                if (container.settings.values.first().creditsScope != scope) return@launch
                _voucherRedemption.value = _voucherRedemption.value.succeeded(receipt)
                _credits.value = _credits.value.copy(
                    summary = _credits.value.summary?.copy(
                        balanceCredits = receipt.balanceCredits,
                        // NV-12: the ring falls back to the new whole-credit balance until the refresh lands.
                        balanceMicro = null,
                        currentTermsVersion = receipt.acceptedTermsVersion,
                        termsAccepted = true,
                        // HA-48: the redeemed voucher leaves the waiting list before the refresh lands.
                        waitingVouchers = _credits.value.summary?.waitingVouchers.orEmpty().filterNot { it.id == waiting?.id },
                    ),
                    loading = false,
                    error = null,
                )
                refreshCredits(force = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient.AuthHttpException) {
                sessionToken?.let { container.reportUnauthorizedSession(e.statusCode, it) }
                if (container.settings.values.first().creditsScope != scope) return@launch
                if (e.statusCode == 409 && e.errorCode == "terms_required") {
                    val latestVersion = e.currentTermsVersion
                    if (!latestVersion.isNullOrBlank()) {
                        _credits.value = _credits.value.copy(
                            summary = _credits.value.summary?.copy(
                                currentTermsVersion = latestVersion,
                                termsAccepted = false,
                            ),
                            error = null,
                        )
                    }
                    _voucherRedemption.value = _voucherRedemption.value.failed(
                        "The Terms changed. Review and accept the current version before redeeming.",
                        termsVersionConflict = true,
                    )
                    refreshCredits(force = true)
                } else {
                    _voucherRedemption.value = _voucherRedemption.value.failed(
                        voucherRedemptionError(e.statusCode, e.errorCode, e.retryAfterSeconds),
                    )
                }
            } catch (_: Exception) {
                _voucherRedemption.value = _voucherRedemption.value.failed(
                    if (waiting != null) "Couldn't redeem the voucher. Retry when online."
                    else "Couldn't redeem the voucher. Your code is still here; retry when online.",
                )
            }
        }
    }

    fun clearVoucherRedemptionError() {
        if (!_voucherRedemption.value.submitting && _voucherRedemption.value.receipt == null) {
            _voucherRedemption.value = _voucherRedemption.value.copy(error = null, termsVersionConflict = false)
        }
    }

    suspend fun offerNutritionPermission(): Boolean = try {
        gateway.availability() == HealthConnectGateway.Availability.AVAILABLE &&
            gateway.writePermission !in gateway.grantedPermissions()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    fun markNutritionPromptSeen(onSaved: () -> Unit) {
        viewModelScope.launch {
            container.settings.markNutritionPromptSeen()
            onSaved()
        }
    }

    fun profilePhoto(filename: String) = container.photos.profilePhoto(filename)

    fun saveProfile(name: String, about: AboutMe, fluids: Int?, steps: Int?, glassMl: Double?, onSaved: () -> Unit) = runProfileAction("Couldn't save your profile.", "Saving your profile…") {
        container.settings.saveProfile(name.trim(), about, fluids, steps, glassMl)
        // CG-09: a saved input or mode change works today's automatic goal out again at once.
        try { container.calorieGoal.recomputeAfterEdit() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        onSaved()
    }

    /** CG-13: Health Connect readings for the Automatic section's preview of unsaved edits. */
    val goalReadings = container.calorieGoal.readings

    fun loadGoalReadings() {
        viewModelScope.launch {
            try { container.calorieGoal.previewReadings() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }

    private val _bodyReadings = MutableStateFlow<BodyReadings?>(null)
    /** CG-23..CG-27: null while reading, and after Personal information closes. */
    val bodyReadings = _bodyReadings.asStateFlow()
    private var bodyRead: Job? = null

    fun loadBodyReadings() {
        bodyRead?.cancel()
        bodyRead = viewModelScope.launch {
            _bodyReadings.value = try {
                container.calorieGoal.bodyReadings()
            } catch (e: CancellationException) { throw e } catch (_: Exception) { BodyReadings(failed = true) }
        }
    }

    fun clearBodyReadings() {
        bodyRead?.cancel()
        _bodyReadings.value = null
    }

    /** CG-26: the weight and height reads the Read from Health Connect button asks for. */
    fun bodyPermissions(): Set<String> = setOf(HealthKind.WEIGHT, HealthKind.HEIGHT).map(gateway::permission).toSet()

    /** CG-17: a permission granted from the Connect row is used at once. */
    fun goalPermissionsChanged() {
        refreshPermissions()
        viewModelScope.launch {
            try {
                container.calorieGoal.recomputeAfterEdit()
                container.calorieGoal.previewReadings()
            } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }

    /** CG-17: the read permissions the automatic goal uses. */
    fun goalPermissions(): Set<String> = com.piyushdoorwar.ahaarly.data.goal.CalorieGoalService.KINDS.map(gateway::permission).toSet()

    fun replaceProfilePhoto(uri: Uri?) = runProfileAction("Couldn't update your profile photo.", "Updating your profile photo…") {
        val replacement = uri?.let { container.photos.saveProfilePhoto(it) }
        val previous = try {
            container.settings.setProfilePhoto(replacement?.name)
        } catch (e: Exception) {
            withContext(Dispatchers.IO) { replacement?.delete() }
            throw e
        }
        withContext(Dispatchers.IO) { previous?.let(::profilePhoto)?.delete() }
    }

    private fun runProfileAction(error: String, pending: String, action: suspend () -> Unit) {
        if (_profileAction.value.busy) return
        _profileAction.value = ProfileAction(busy = true, pending = pending)
        viewModelScope.launch {
            _profileAction.value = try {
                action()
                ProfileAction()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ProfileAction(error = error)
            }
        }
    }

    /** HX-01: sharing a kind needs its Health Connect read permission. LK-31: the switch shows the saved value. */
    fun setShared(kind: HealthKind, on: Boolean) = writePreference(HealthSwitchPreference.shared(kind)) {
        container.settings.setShared(kind, on)
    }

    /** LK-31: dashboard sources and drink sync save through ST-21, so a failed write keeps the saved value. */
    fun setDashboardSource(source: DashboardSource, enabled: Boolean) =
        writePreference(HealthSwitchPreference.source(source)) { container.settings.setDashboardSource(source, enabled) }

    fun setHydrationSync(enabled: Boolean) =
        writePreference(HealthSwitchPreference.DRINK_SYNC) { container.settings.setHydrationSync(enabled) }


    fun markHostedAiIntroSeen(accountId: String, onSaved: () -> Unit, onError: () -> Unit) {
        viewModelScope.launch {
            try {
                if (container.settings.markHostedAiIntroSeen(accountId)) {
                    container.telemetry.recordOnboarding("hosted_ai_intro_seen")
                    onSaved()
                } else onError()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { onError() }
        }
    }

    fun markQuickNoticeSeen(onSaved: () -> Unit) {
        viewModelScope.launch { container.settings.markQuickNoticeSeen(); onSaved() }
    }

    fun setPhotoDays(days: Int) = writePreference(SettingsPreference.PHOTO_RETENTION) {
        container.settings.setPhotoDays(days)
    }

    /** ST-15, ST-21, OB-05: persist before reporting success; keep privacy cleanup retryable. */
    fun setDiagnosticsEnabled(enabled: Boolean) = writePreference(SettingsPreference.DIAGNOSTICS) { persisted ->
        container.telemetry.setDiagnosticsEnabled(enabled, persisted)
    }

    /** DH-28: the water reminder saves at once, outside the Daily targets draft (PR-18). */
    fun setWaterReminder(value: com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderSettings) =
        writePreference(SettingsPreference.WATER_REMINDER) { container.settings.setWaterReminder(value) }

    fun markWaterReminderAsked() = viewModelScope.launch {
        try { container.settings.markWaterReminderAsked() }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { }
    }

    fun setTheme(value: com.piyushdoorwar.ahaarly.core.look.ThemeChoice) = writePreference(SettingsPreference.THEME) { container.settings.setTheme(value) }

    fun setAppLock(on: Boolean) = writePreference(SettingsPreference.APP_LOCK) { container.settings.setAppLock(on) }

    fun setLockAfter(value: com.piyushdoorwar.ahaarly.core.privacy.LockAfter) = writePreference(SettingsPreference.APP_LOCK) { container.settings.setLockAfter(value) }

    internal val appLock get() = container.appLock

    fun setHideRecentsPreview(enabled: Boolean) = writePreference(SettingsPreference.RECENTS_PREVIEW) {
        container.settings.setHideRecentsPreview(enabled)
    }

    fun setShowLabelInsights(enabled: Boolean) = writePreference(SettingsPreference.LABEL_INSIGHTS) {
        container.settings.setShowLabelInsights(enabled)
    }

    fun setSavePackagedFoods(enabled: Boolean) = writePreference(SettingsPreference.PACKAGED_FOODS) {
        container.settings.setSavePackagedFoods(enabled)
    }

    fun setShareCatalogProducts(enabled: Boolean) = writePreference(SettingsPreference.CATALOG_SHARING) { persisted ->
        // Recover interrupted opt-out cleanup even after process recreation, before enabling.
        if (enabled && !container.settings.values.first().shareCatalogProducts) {
            clearPendingCatalogShares()
        }
        container.settings.setShareCatalogProducts(enabled)
        if (!enabled) {
            persisted()
            clearPendingCatalogShares()
        }
    }

    private suspend fun clearPendingCatalogShares() {
        CatalogDraftWorker.cancelPendingAndWait(getApplication())
        container.database.dayDao().cancelPackagedShares()
    }

    fun retryPreference(key: PreferenceKey) {
        val work = preferenceRetries[key] ?: return
        writePreference(key, retry = true, work = work)
    }

    private fun writePreference(key: PreferenceKey, retry: Boolean = false, work: suspend (() -> Unit) -> Unit) {
        val before = _preferenceWrites.value
        val started = before.start(key, retry)
        if (started == before) return
        preferenceRetries[key] = work
        _preferenceWrites.value = started
        viewModelScope.launch {
            try {
                work { _preferenceWrites.value = _preferenceWrites.value.persisted(key) }
                _preferenceWrites.value = _preferenceWrites.value.succeed(key)
                preferenceRetries.remove(key)
            } catch (e: CancellationException) {
                _preferenceWrites.value = _preferenceWrites.value.fail(key)
                throw e
            } catch (_: Exception) {
                _preferenceWrites.value = _preferenceWrites.value.fail(key)
            }
        }
    }

    fun requestUsageClear() {
        _usageClear.value = _usageClear.value.open()
    }

    fun cancelUsageClear() {
        _usageClear.value = _usageClear.value.dismiss()
    }

    fun clearUsage() {
        val before = _usageClear.value
        val started = before.start()
        if (started == before) return
        _usageClear.value = started
        viewModelScope.launch {
            try {
                container.database.dayDao().clearUsage()
                _usageClear.value = started.succeed()
            } catch (e: CancellationException) {
                _usageClear.value = started.fail()
                throw e
            } catch (_: Exception) {
                _usageClear.value = started.fail()
            }
        }
    }

}
