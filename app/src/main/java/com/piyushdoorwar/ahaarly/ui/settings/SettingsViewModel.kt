package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.claude.claudeError
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.data.catalog.CatalogDraftWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class KeyState(val ending: String? = null, val busy: Boolean = false, val message: String? = null,
    val verifiedSaveId: String? = null)
data class ProfileAction(val busy: Boolean = false, val error: String? = null, val pending: String? = null)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    val gateway = container.health
    val settings = container.settings.values.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val usage = container.database.dayDao().observeUsage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val loggedMealGroups = container.database.dayDao().observeLoggedMealGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _key = MutableStateFlow(KeyState())
    val key = _key.asStateFlow()
    private val _credits = MutableStateFlow(CreditsLoadState())
    val credits = _credits.asStateFlow()
    private val _voucherRedemption = MutableStateFlow(VoucherRedemptionState())
    val voucherRedemption = _voucherRedemption.asStateFlow()
    private var creditsRefreshRequestId = 0L
    private val _keyRemoval = MutableStateFlow(KeyRemovalFeedback())
    val keyRemoval = _keyRemoval.asStateFlow()
    private val _permissions = MutableStateFlow<Set<String>>(emptySet())
    val permissions = _permissions.asStateFlow()
    private val _profileAction = MutableStateFlow(ProfileAction())
    val profileAction = _profileAction.asStateFlow()
    private val _usageClear = MutableStateFlow(UsageClearFeedback())
    val usageClear = _usageClear.asStateFlow()
    private val _preferenceWrites = MutableStateFlow(PreferenceWriteFeedback())
    val preferenceWrites = _preferenceWrites.asStateFlow()
    private val preferenceRetries = mutableMapOf<PreferenceKey, suspend (() -> Unit) -> Unit>()

    init {
        viewModelScope.launch { container.settings.initializeDashboard() }
        runKeyAction { it.copy(ending = container.keys.ending()) }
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
        if (_credits.value.loading && !force) return
        val requestId = ++creditsRefreshRequestId
        _credits.value = _credits.value.refreshing()
        viewModelScope.launch {
            try {
                val session = container.sessions.useSaved()
                if (session.isNullOrBlank()) {
                    if (requestId == creditsRefreshRequestId) {
                        _credits.value = _credits.value.failed("Sign in again to view credits.")
                    }
                    return@launch
                }
                val summary = container.authClient.fetchCreditsSummary(session)
                if (requestId == creditsRefreshRequestId) _credits.value = _credits.value.loaded(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient.AuthHttpException) {
                if (requestId == creditsRefreshRequestId) {
                    _credits.value = _credits.value.failed(creditsLoadError(e.statusCode))
                }
            } catch (_: Exception) {
                if (requestId == creditsRefreshRequestId) _credits.value = _credits.value.failed(creditsLoadError(null))
            }
        }
    }

    fun clearVoucherRedemption() {
        if (!_voucherRedemption.value.submitting) _voucherRedemption.value = VoucherRedemptionState()
    }

    fun updateVoucherCode(code: String) {
        _voucherRedemption.value = _voucherRedemption.value.withCode(code)
    }

    fun redeemVoucher(acceptedTermsVersion: String?) {
        val currentRedemption = _voucherRedemption.value
        val code = currentRedemption.code
        if (currentRedemption.submitting || currentRedemption.receipt != null) return
        if (code.isBlank()) {
            _voucherRedemption.value = currentRedemption.failed("Enter a voucher code.")
            return
        }
        _voucherRedemption.value = currentRedemption.started()
        viewModelScope.launch {
            try {
                val session = container.sessions.useSaved()
                if (session.isNullOrBlank()) {
                    _voucherRedemption.value = _voucherRedemption.value.failed("Sign in again to redeem a voucher.")
                    return@launch
                }
                val receipt = container.authClient.redeemVoucher(session, code, acceptedTermsVersion)
                _voucherRedemption.value = _voucherRedemption.value.succeeded(receipt)
                _credits.value = _credits.value.copy(
                    summary = _credits.value.summary?.copy(
                        balanceCredits = receipt.balanceCredits,
                        currentTermsVersion = receipt.acceptedTermsVersion,
                        termsAccepted = true,
                    ),
                    loading = false,
                    error = null,
                )
                refreshCredits(force = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient.AuthHttpException) {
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
                    "Couldn't redeem the voucher. Your code is still here; retry when online.",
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

    fun saveKey(text: String): String? {
        if (_key.value.busy || _keyRemoval.value.dialogOpen) return null
        _keyRemoval.value = KeyRemovalFeedback()
        val saveId = java.util.UUID.randomUUID().toString()
        runKeyAction {
            val value = text.trim()
            container.keys.save(value)
            container.telemetry.recordOnboarding("key_saved")
            val saved = it.copy(ending = value.takeLast(4))
            _key.value = saved.copy(busy = true)
            // ST-07: retain the previous model list if refresh fails.
            refreshModels(value, saved, saveId)
        }
        return saveId
    }

    fun testKey() = runKeyAction {
        val saved = container.keys.useSaved() ?: return@runKeyAction it.copy(message = "Save a key first.")
        refreshModels(saved, it)
    }

    private suspend fun refreshModels(saved: String, state: KeyState, saveId: String? = null): KeyState {
        _key.value = state.copy(busy = true, message = "Loading models…")
        return try {
            val models = container.claude.models(saved)
            container.settings.cacheModels(models)
            state.copy(message = "Key accepted.", verifiedSaveId = saveId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state.copy(message = claudeError(e, testing = true))
        }
    }

    fun requestKeyRemoval() {
        if (!_key.value.busy) _keyRemoval.value = _keyRemoval.value.open()
    }

    fun cancelKeyRemoval() {
        _keyRemoval.value = _keyRemoval.value.dismiss()
    }

    fun removeKey() {
        val before = _keyRemoval.value
        val started = before.start()
        if (_key.value.busy || started == before) return
        _keyRemoval.value = started
        val original = _key.value.copy(verifiedSaveId = null)
        _key.value = original.copy(busy = true)
        viewModelScope.launch {
            try {
                // Idempotent, including retries after the ciphertext was already removed.
                container.keys.clear()
                _keyRemoval.value = _keyRemoval.value.deleted()
                _key.value = original.copy(ending = null, busy = true, message = null)
                container.settings.clearModels()
                _key.value = KeyState(message = "Key removed")
                _keyRemoval.value = _keyRemoval.value.succeed()
            } catch (e: CancellationException) {
                finishKeyRemovalFailure(original)
                throw e
            } catch (_: Exception) {
                finishKeyRemovalFailure(original)
            }
        }
    }

    private fun finishKeyRemovalFailure(original: KeyState) {
        val failed = _keyRemoval.value.fail()
        _key.value = if (failed.keyDeleted) KeyState(message = failed.error) else original
        _keyRemoval.value = failed
    }

    fun profilePhoto(filename: String) = container.photos.profilePhoto(filename)

    fun saveProfile(name: String, about: AboutMe, fluids: Int?, steps: Int?, onSaved: () -> Unit) = runProfileAction("Couldn't save your profile.", "Saving your profile…") {
        container.settings.saveProfile(name.trim(), about, fluids, steps)
        onSaved()
    }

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

    fun setGlassSize(ml: Double) = writePreference(SettingsPreference.GLASS_SIZE) {
        container.settings.setGlassSize(ml)
    }

    fun markAiSetupSeen(accountId: String, onSaved: () -> Unit, onError: () -> Unit) {
        viewModelScope.launch {
            try {
                if (container.settings.markAiSetupSeen(accountId)) onSaved() else onError()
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

    fun setMealPlanSuggestion(enabled: Boolean) = writePreference(SettingsPreference.MEAL_SUGGESTION) {
        container.settings.setMealPlanSuggestion(enabled)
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

    private fun runKeyAction(run: suspend (KeyState) -> KeyState) {
        val state = _key.value.copy(verifiedSaveId = null)
        if (state.busy || _keyRemoval.value.dialogOpen) return
        _key.value = state.copy(busy = true, message = null)
        viewModelScope.launch {
            _key.value = try {
                run(state).copy(busy = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _key.value.copy(busy = false, message = "Couldn't access the encrypted API key.")
            }
        }
    }
}
