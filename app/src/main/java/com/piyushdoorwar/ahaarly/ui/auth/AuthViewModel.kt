package com.piyushdoorwar.ahaarly.ui.auth

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.auth.AuthConfig
import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import com.piyushdoorwar.ahaarly.core.auth.HydratedLocalProfile
import com.piyushdoorwar.ahaarly.core.auth.RemoteUserSummary
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.auth.GoogleCredentialHelper
import com.piyushdoorwar.ahaarly.data.auth.GoogleIdTokenOutcome
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface AuthGateState {
    data object Loading : AuthGateState
    data class SignedOut(val busy: Boolean = false, val error: String? = null) : AuthGateState
    data class SignedIn(val account: SignedInAccount, val signingOut: Boolean = false) : AuthGateState
}

/** GA-05, GA-06: manages mandatory Google Sign-In, Tink session persistence, and background profile sync. */
class AuthViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val _state = MutableStateFlow<AuthGateState>(AuthGateState.Loading)
    val state = _state.asStateFlow()
    private var refreshing = false
    private val sessionChanges = Mutex()
    private val profileSync = Mutex()

    init {
        viewModelScope.launch {
            restoreSavedSession()
        }
    }

    private suspend fun restoreSavedSession() {
        val token = try {
            container.sessions.useSaved()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val prefs = container.settings.values.first()
        val cachedAccount = prefs.account
        if (token == null || cachedAccount == null) {
            if (token != null || cachedAccount != null) {
                ignoreFailure { container.sessions.clear() }
                ignoreFailure { container.settings.clearAccount() }
            }
            _state.value = AuthGateState.SignedOut()
            return
        }
        if (!container.settings.claimLocalLibrary(cachedAccount.id)) {
            clearLocalSession(ORIGINAL_ACCOUNT_REQUIRED)
            return
        }
        _state.value = AuthGateState.SignedIn(cachedAccount)
        refreshIfDue()
        pushPendingProfile()
    }

    fun signInWithGoogle(activityContext: Context) {
        if (container.backendVersion.currentRequirement() != null) return
        val current = _state.value
        if (current is AuthGateState.SignedOut && current.busy) return
        _state.value = AuthGateState.SignedOut(busy = true)
        viewModelScope.launch {
            when (val google = GoogleCredentialHelper.requestIdToken(activityContext)) {
                GoogleIdTokenOutcome.Cancelled -> _state.value = AuthGateState.SignedOut()
                is GoogleIdTokenOutcome.Failed -> _state.value = AuthGateState.SignedOut(error = google.message)
                is GoogleIdTokenOutcome.Success -> completeSignIn(google.idToken)
            }
        }
    }

    private suspend fun completeSignIn(idToken: String) {
        try {
            val result = container.authClient.exchangeGoogleIdToken(idToken)
            val account = SignedInAccount.from(result.user)
            if (!container.settings.claimLocalLibrary(account.id)) {
                _state.value = AuthGateState.SignedOut(error = ORIGINAL_ACCOUNT_REQUIRED)
                ignoreFailure { container.authClient.logout(result.sessionToken) }
                return
            }
            container.sessions.save(result.sessionToken)
            val now = System.currentTimeMillis()
            container.settings.saveAccount(account, now)
            if (hydrateLocalSettings(result.user)) container.settings.queueProfileSync()
            _state.value = AuthGateState.SignedIn(account)
            syncLocalProfile()
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendAuthClient.AuthHttpException) {
            val message = when (e.statusCode) {
                403 -> "This Google account is disabled for Ahaarly."
                401 -> "Google account verification failed. Use a verified Google account and try again."
                429 -> "Too many sign-in attempts. Wait a minute and try again."
                BackendAuthClient.UPDATE_REQUIRED -> "Update required"
                else -> "Ahaarly sign-in service is temporarily unavailable. Try again shortly."
            }
            _state.value = AuthGateState.SignedOut(error = message)
        } catch (_: Exception) {
            clearLocalSession("Couldn't reach Ahaarly to verify your sign-in. Check your internet connection and try again.")
        }
    }

    fun onResume() {
        if (_state.value is AuthGateState.SignedIn) {
            viewModelScope.launch {
                refreshIfDue()
                pushPendingProfile()
            }
        }
    }

    private suspend fun refreshIfDue() {
        if (refreshing) return
        val prefs = container.settings.values.first()
        val now = System.currentTimeMillis()
        if (!AuthPolicy.isRefreshDue(prefs.accountCheckedAt, now)) return
        val token = runCatching { container.sessions.useSaved() }.getOrNull() ?: return
        refreshing = true
        try {
            val remote = container.authClient.fetchMe(token)
            sessionChanges.withLock {
                val current = matchingSession(token) ?: return@withLock
                val updatedAccount = SignedInAccount.from(remote)
                if (updatedAccount.id != current.account.id) return@withLock
                container.settings.saveAccount(updatedAccount, System.currentTimeMillis())
                hydrateLocalSettings(remote)
                _state.value = current.copy(account = updatedAccount)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendAuthClient.AuthHttpException) {
            if (AuthPolicy.isAuthoritativeSignOutStatus(e.statusCode)) {
                rejectSession(e.statusCode, token)
            }
        } catch (_: Exception) {
            // GA-06: offline or transient errors keep the user signed in.
        } finally {
            refreshing = false
        }
    }

    fun syncLocalProfile() {
        if (_state.value !is AuthGateState.SignedIn) return
        viewModelScope.launch { pushPendingProfile() }
    }

    private suspend fun pushPendingProfile() = profileSync.withLock {
        if (_state.value !is AuthGateState.SignedIn) return@withLock
        val token = runCatching { container.sessions.useSaved() }.getOrNull() ?: return@withLock
        val prefs = container.settings.values.first()
        val version = prefs.profileSyncVersion ?: return@withLock
        val today = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault())
        val targets = prefs.dashboard.targetsOn(today)
        val notices = buildSet {
            prefs.account?.seenNotices?.let(::addAll)
            if (prefs.nutritionPromptSeen) add(AuthConfig.NOTICE_NUTRITION_PROMPT)
            if (prefs.quickNoticeSeen) add(AuthConfig.NOTICE_QUICK_ENTRY)
            if (prefs.aiSetupSeen) add(AuthConfig.NOTICE_AI_SETUP)
        }
        val payload = AuthPolicy.toUpdatePayload(
            profileName = prefs.profileName,
            aboutMe = prefs.aboutMe,
            fluidsTarget = targets.fluids,
            stepsTarget = targets.steps,
            seenNotices = notices,
        )
        try {
            val remote = container.authClient.updateProfile(token, payload)
            sessionChanges.withLock update@{
                val current = matchingSession(token) ?: return@update
                val updated = SignedInAccount.from(remote)
                if (updated.id != current.account.id) return@update
                container.settings.saveAccount(updated, System.currentTimeMillis(), syncedProfile = version)
                _state.value = current.copy(account = updated)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendAuthClient.AuthHttpException) {
            if (AuthPolicy.isAuthoritativeSignOutStatus(e.statusCode)) {
                rejectSession(e.statusCode, token)
            }
        } catch (_: Exception) {
            // Will re-sync on the next online profile save or refresh.
        }
    }

    fun rejectSession(status: Int, rejectedSession: String) {
        if (!AuthPolicy.isAuthoritativeSignOutStatus(status)) return
        viewModelScope.launch {
            sessionChanges.withLock {
                if (matchingSession(rejectedSession) == null) return@withLock
                clearLocalSession(if (status == 403) {
                    "Your Ahaarly account access was disabled."
                } else {
                    "Your session expired. Sign in with Google again to continue."
                })
            }
        }
    }

    private suspend fun matchingSession(expected: String): AuthGateState.SignedIn? {
        val current = _state.value as? AuthGateState.SignedIn ?: return null
        return current.takeIf { !it.signingOut && container.sessions.useSaved() == expected }
    }

    fun signOut() {
        val current = _state.value
        if (current !is AuthGateState.SignedIn || current.signingOut) return
        _state.value = current.copy(signingOut = true)
        viewModelScope.launch {
            val token = sessionChanges.withLock {
                val saved = runCatching { container.sessions.useSaved() }.getOrNull()
                clearLocalSession(error = null)
                saved
            }
            if (token != null) ignoreFailure { container.authClient.logout(token) }
        }
    }

    private suspend fun hydrateLocalSettings(remote: RemoteUserSummary): Boolean {
        val prefs = container.settings.values.first()
        if (prefs.profileSyncVersion != null) return true
        val today = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault())
        val local = HydratedLocalProfile(
            profileName = prefs.profileName,
            aboutMe = prefs.aboutMe,
            targets = prefs.dashboard.targetsOn(today),
            nutritionPromptSeen = prefs.nutritionPromptSeen,
        )
        val merged = AuthPolicy.mergeRemoteIntoLocal(local, remote)
        if (merged != local) {
            container.settings.applyHydratedProfile(merged)
        }
        return local.hasLocalCustomizations
    }

    private suspend fun clearLocalSession(error: String?) {
        ignoreFailure { container.sessions.clear() }
        ignoreFailure { container.settings.clearAccount() }
        _state.value = AuthGateState.SignedOut(error = error)
    }

    private suspend inline fun ignoreFailure(block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}

private const val ORIGINAL_ACCOUNT_REQUIRED = "Sign in with the Google account you first used on this device."
