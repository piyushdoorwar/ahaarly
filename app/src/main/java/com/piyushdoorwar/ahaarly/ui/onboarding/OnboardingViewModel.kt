package com.piyushdoorwar.ahaarly.ui.onboarding

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.onboarding.BackupResult
import com.piyushdoorwar.ahaarly.core.onboarding.OnboardingPermission
import com.piyushdoorwar.ahaarly.core.onboarding.OnboardingProgress
import com.piyushdoorwar.ahaarly.core.onboarding.PermissionResult
import com.piyushdoorwar.ahaarly.core.onboarding.SatisfiedFacts
import com.piyushdoorwar.ahaarly.core.onboarding.StepMark
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Spec 39 ON-01..ON-14 for steps 2 to 6 (step 1 lives in the sign-in gate, see AuthViewModel). Progress is kept in
 * local DataStore on every change (ON-02) and never leaves the phone (ON-01).
 */
class OnboardingViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val gateway = container.health

    val progress: StateFlow<OnboardingProgress?> = container.settings.values.map { it.onboarding }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The permission whose system dialog should be on screen now, if any (ON-06). The screen launches it. */
    private val _asking = MutableStateFlow<OnboardingPermission?>(null)
    val asking = _asking.asStateFlow()
    private var queue: List<OnboardingPermission> = emptyList()
    private var advanceWhenDone = false
    /** Health Connect grants held before the request on screen, so a later grant turns on only what it adds. */
    private var healthBefore: Set<String>? = null
    private val writes = Mutex()

    fun healthAvailable(): Boolean = gateway.availability() == HealthConnectGateway.Availability.AVAILABLE
    fun healthPermissions(): Set<String> = gateway.onboardingPermissions()
    fun healthNeedsUpdate(): Boolean = gateway.availability() == HealthConnectGateway.Availability.NEEDS_UPDATE
    fun healthContract() = gateway.permissionContract()
    fun healthSettingsIntent() = gateway.manageDataIntent()

    /** ON-13: an install with no progress yet starts after Terms; what is already granted or connected starts done. */
    fun ensureStarted(accountId: String) {
        viewModelScope.launch {
            if (container.settings.values.first().onboarding != null) return@launch
            container.settings.saveOnboarding(OnboardingProgress().startingAfterTerms().preSatisfy(facts(accountId)))
        }
    }

    private suspend fun facts(accountId: String): SatisfiedFacts {
        val granted = mutableSetOf<OnboardingPermission>()
        val revoked = mutableSetOf<OnboardingPermission>()
        val context = getApplication<Application>()
        fun check(row: OnboardingPermission, permission: String) {
            if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) granted += row
            else revoked += row
        }
        check(OnboardingPermission.CAMERA, Manifest.permission.CAMERA)
        check(OnboardingPermission.MICROPHONE, Manifest.permission.RECORD_AUDIO)
        if (healthAvailable()) {
            val health = try { gateway.grantedPermissions() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            if (health != null) {
                val wanted = gateway.onboardingPermissions()
                if (health.containsAll(wanted)) granted += OnboardingPermission.HEALTH_CONNECT
                else if (wanted.none { it in health }) revoked += OnboardingPermission.HEALTH_CONNECT
            }
        }
        val drive = try { container.drive.status.first().owner == accountId } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        return SatisfiedFacts(granted, drive, revoked)
    }

    /**
     * ON-06, ON-11: read what the system allows now, on opening the rows and on coming back to the app, so a row
     * never says more or less than the system does.
     */
    fun refreshGranted(accountId: String) {
        viewModelScope.launch {
            val facts = facts(accountId)
            update { it.withSystemState(facts) }
        }
    }

    /** ON-14: replay steps 2 to 6. The unfinished progress makes the app show the setup again. */
    fun runAgain(accountId: String) {
        viewModelScope.launch {
            val facts = facts(accountId)
            update { it.runAgain(facts) }
        }
    }

    fun update(change: (OnboardingProgress) -> OnboardingProgress) {
        viewModelScope.launch {
            writes.withLock {
                val current = container.settings.values.first().onboarding ?: return@withLock
                val next = change(current)
                if (next != current) container.settings.saveOnboarding(next)
            }
        }
    }

    fun advance(mark: StepMark) = update { it.advance(mark) }
    fun back() = update { it.goBack() }
    fun finish() = update { it.finish() }
    fun markBackup(result: BackupResult) = update { it.copy(backup = result) }
    fun markCreditsAvailable() = update { if (it.creditsAvailable) it else it.copy(creditsAvailable = true) }
    fun markCreditsRedeemed() = update { if (it.creditsRedeemed) it else it.copy(creditsRedeemed = true) }
    /** BL-11: a purchase grant or a redeemed voucher ticks the step; the later one sets the status line. */
    fun markCreditsAdded(byPurchase: Boolean) = update { it.creditsAdded(byPurchase) }

    /** ON-06: Allow all asks every row that is still new, one system dialog after another. */
    fun allowAll() {
        queue = (progress.value ?: return).permissionQueue(healthAvailable())
        advanceWhenDone = true
        askNext()
    }

    /** ON-06: a row can also be tapped to ask for that one permission. */
    fun ask(permission: OnboardingPermission) {
        queue = listOf(permission)
        advanceWhenDone = false
        askNext()
    }

    private fun askNext() {
        _asking.value = queue.firstOrNull()
        queue = queue.drop(1)
        if (_asking.value == null && advanceWhenDone) {
            advanceWhenDone = false
            update { it.advance(if (it.anyPermissionAllowed()) StepMark.DONE else StepMark.SKIPPED) }
        }
    }

    /** ON-06, ON-11: record the answer locally and ask the next one. */
    fun onResult(
        permission: OnboardingPermission, granted: Boolean,
        rationaleBefore: Boolean = false, rationaleAfter: Boolean = false,
    ) {
        update { it.answered(permission, granted, rationaleBefore, rationaleAfter) }
        askNext()
    }

    suspend fun rememberHealthGrants() {
        healthBefore = try { gateway.grantedPermissions() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    /**
     * ON-06: in the setup one Health Connect request covers every type, so everything that depends on it turns on:
     * nutrition and hydration dashboard reads, drink saving, and sharing health summaries with Claude (operator
     * 2026-12-18). Each switch can be turned off in Settings > Health Connect.
     *
     * ON-14: [turnOn] is false on Settings > Permissions, where a tap grants the permission and nothing else. A
     * replayed setup turns on only what this request newly allowed, so a switch turned off earlier stays off.
     */
    fun onHealthResult(granted: Set<String>, turnOn: Boolean) {
        viewModelScope.launch {
            val allowed = granted.any { it in gateway.onboardingPermissions() }
            if (allowed && turnOn) {
                // Unknown earlier grants (the process was rebuilt) turn nothing on in a replay.
                val added = if (progress.value?.rerun != true) granted
                    else healthBefore?.let { granted - it }.orEmpty()
                for (source in DashboardSource.entries) {
                    if (gateway.dashboardPermission(source) in added) container.settings.setDashboardSource(source, true)
                }
                if (gateway.hydrationWritePermission in added) container.settings.setHydrationSync(true)
                for (kind in HealthKind.entries) {
                    if (gateway.permission(kind) in added) container.settings.setShared(kind, true)
                }
            }
            onResult(OnboardingPermission.HEALTH_CONNECT, allowed)
        }
    }
}
