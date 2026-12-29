package com.piyushdoorwar.ahaarly.ui.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.auth.AuthConfig
import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import com.piyushdoorwar.ahaarly.core.auth.DeletionNotice
import com.piyushdoorwar.ahaarly.core.auth.GoogleSignInResult
import com.piyushdoorwar.ahaarly.core.auth.HydratedLocalProfile
import com.piyushdoorwar.ahaarly.core.auth.RemoteUserSummary
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.core.auth.WaitlistReceipt
import com.piyushdoorwar.ahaarly.core.onboarding.TermsGate
import com.piyushdoorwar.ahaarly.ui.onboarding.TermsAsset
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.auth.GoogleIdTokenOutcome
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface AuthGateState {
    data object Loading : AuthGateState
    data class SignedOut(val busy: Boolean = false, val error: String? = null,
        val deletion: DeletionNotice? = null, val rebind: Boolean = false,
        val waitlist: WaitlistReceipt? = null, val recoveryOperation: RecoveryOperation? = null,
        /** ON-04: set while the Terms step is open. The Google ID token waits in memory; no account exists yet. */
        val terms: TermsGate? = null) : AuthGateState
    data class SignedIn(val account: SignedInAccount, val signingOut: Boolean = false,
        val deletionRequest: DeletionRequestFeedback = DeletionRequestFeedback(),
        val everywhere: SignOutEverywhereFeedback = SignOutEverywhereFeedback()) : AuthGateState {
        val accountActionBusy: Boolean get() = signingOut || deletionRequest.busy || everywhere.busy
    }
}

/** GA-05, GA-06: manages mandatory Google Sign-In, Tink session persistence, and background profile sync. */
class AuthViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val _state = MutableStateFlow<AuthGateState>(AuthGateState.Loading)
    val state = _state.asStateFlow()
    private val refreshMutex = Mutex()
    private var lastWaitlistCheck = -60_000L
    private val sessionChanges = Mutex()
    private val profileSync = Mutex()
    private var pendingRebind: GoogleSignInResult? = null
    /** ON-04: the verified Google token, held in memory only until the user agrees to the Terms. */
    private class PendingTerms(val idToken: String, val deletion: DeletionNotice?, val waiting: WaitlistReceipt?)
    private var pendingTerms: PendingTerms? = null

    init {
        viewModelScope.launch {
            restoreSavedSession()
        }
        viewModelScope.launch {
            container.sessions.sessionLost.collect {
                clearLocalSession("Your saved sign-in expired. Please sign in again.")
            }
        }
        viewModelScope.launch {
            container.unauthorizedSessions.collect { (statusCode, token) ->
                rejectSession(statusCode, token)
            }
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
        // A process death can occur after the server commits but before a receipt arrives.
        // Never reopen the cached session while an unresolved deletion submission is marked.
        if (prefs.deletionCheckRequired) {
            clearLocalSession(DELETION_CHECK_MESSAGE)
            return
        }
        if (token == null || cachedAccount == null) {
            if (token != null || cachedAccount != null) {
                ignoreFailure { container.sessions.clear() }
                ignoreFailure { container.settings.clearAccount() }
            }
            _state.value = AuthGateState.SignedOut(waitlist = prefs.waitlist)
            return
        }
        if (!container.settings.claimLocalLibrary(cachedAccount.id, cachedAccount.googleSubjectHash)) {
            clearLocalSession(ORIGINAL_ACCOUNT_REQUIRED)
            return
        }
        _state.value = AuthGateState.SignedIn(cachedAccount)
        refreshIfDue()
        pushPendingProfile()
    }

    fun shouldCheckWaitlistOnOpen(): Boolean {
        val current = _state.value as? AuthGateState.SignedOut ?: return false
        if (current.waitlist == null || current.busy) return false
        // Credential Manager can resume the Activity after its own prompt. Avoid loops.
        return android.os.SystemClock.elapsedRealtime() - lastWaitlistCheck >= 15_000L
    }

    fun leaveWaitlist() {
        val current = _state.value as? AuthGateState.SignedOut ?: return
        if (current.busy || current.waitlist == null) return
        _state.value = current.copy(busy = true, error = null, recoveryOperation = RecoveryOperation.LEAVE_WAITLIST)
        viewModelScope.launch {
            try {
                container.settings.saveWaitlist(null)
                _state.value = AuthGateState.SignedOut()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { _state.value = current.copy(error = "Couldn't clear the waiting screen. Try again.") }
        }
    }

    /** APP-15: activity-scoped coroutine obtains the Google ID token and hands only the outcome to this ViewModel. */
    fun beginGoogleSignIn(deletion: DeletionNotice? = null): Boolean {
        if (container.backendVersion.currentRequirement() != null) return false
        val current = _state.value as? AuthGateState.SignedOut ?: return false
        if (current.busy || current.rebind) return false
        lastWaitlistCheck = android.os.SystemClock.elapsedRealtime()
        val operation = when {
            deletion?.error == "deletion_pending" -> RecoveryOperation.CANCEL_DELETION
            deletion != null -> RecoveryOperation.RESTART
            current.waitlist != null -> RecoveryOperation.CHECK_WAITLIST
            else -> null
        }
        _state.value = current.copy(busy = true, error = null, recoveryOperation = operation)
        return true
    }

    /** Runs the picker in this ViewModel's scope so a rotation does not cancel it. */
    fun launchGoogleSignIn(deletion: DeletionNotice?, request: suspend () -> GoogleIdTokenOutcome) {
        viewModelScope.launch {
            val outcome = try {
                request()
            } catch (e: CancellationException) {
                finishGoogleSignIn(GoogleIdTokenOutcome.Cancelled, deletion)
                throw e
            }
            finishGoogleSignIn(outcome, deletion)
        }
    }

    fun finishGoogleSignIn(google: GoogleIdTokenOutcome, deletion: DeletionNotice? = null) {
        val current = _state.value as? AuthGateState.SignedOut ?: return
        when (google) {
            GoogleIdTokenOutcome.Cancelled -> _state.value = current.copy(busy = false)
            is GoogleIdTokenOutcome.Failed -> _state.value = current.copy(busy = false, error = google.message)
            is GoogleIdTokenOutcome.Success -> viewModelScope.launch {
                if (needsTerms(deletion, current)) {
                    // ON-04: nothing is sent to Ahaarly, so no account exists, until the user agrees.
                    pendingTerms = PendingTerms(google.idToken, deletion, current.waitlist)
                    _state.value = current.copy(busy = false, error = null, recoveryOperation = null, terms = TermsGate())
                } else completeSignIn(google.idToken, deletion, current.waitlist)
            }
        }
    }

    /** ON-04 phase 1: a new sign-in needs the Terms step unless this phone already accepted the current version. */
    private suspend fun needsTerms(deletion: DeletionNotice?, current: AuthGateState.SignedOut): Boolean {
        if (deletion != null || current.waitlist != null || current.rebind) return false
        val accepted = container.settings.values.first().termsAcceptedVersion
        return accepted != TermsAsset.version(getApplication())
    }

    fun termsRead() = updateTerms { if (it.read) it else it.copy(read = true) }

    fun termsChecked(checked: Boolean) = updateTerms { if (it.checkEnabled) it.copy(checked = checked) else it }

    /** ON-04: leaving the Terms step discards the token and stores nothing. */
    fun declineTerms() {
        val current = _state.value as? AuthGateState.SignedOut ?: return
        if (current.terms == null || current.terms.pending) return
        pendingTerms = null
        _state.value = AuthGateState.SignedOut(waitlist = current.waitlist)
    }

    fun agreeTerms() {
        val current = _state.value as? AuthGateState.SignedOut ?: return
        val gate = current.terms ?: return
        val pending = pendingTerms ?: return
        if (!gate.agreeEnabled) return
        _state.value = current.copy(terms = gate.copy(pending = true, error = ""))
        viewModelScope.launch {
            try {
                container.settings.acceptTerms(TermsAsset.version(getApplication()), System.currentTimeMillis())
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                updateTerms { it.copy(pending = false, error = "Couldn't save your agreement. Try again.") }
                return@launch
            }
            pendingTerms = null
            completeSignIn(pending.idToken, pending.deletion, pending.waiting, afterTerms = true)
        }
    }

    private fun updateTerms(change: (TermsGate) -> TermsGate) {
        val current = _state.value as? AuthGateState.SignedOut ?: return
        val gate = current.terms ?: return
        _state.value = current.copy(terms = change(gate))
    }

    private suspend fun completeSignIn(idToken: String, deletion: DeletionNotice?, waiting: WaitlistReceipt?, afterTerms: Boolean = false) {
        try {
            val result = container.authClient.exchangeGoogleIdToken(idToken,
                cancelDeletion = deletion?.error == "deletion_pending",
                startNew = deletion?.error == "account_deleted", reference = deletion?.reference,
                expectedAccountId = waiting?.accountId)
            val account = SignedInAccount.from(result.user)
            if (!container.settings.claimLocalLibrary(account.id, account.googleSubjectHash)) {
                if (container.settings.canRebindLocalLibrary(account.id, account.googleSubjectHash)) {
                    pendingRebind = result
                    _state.value = AuthGateState.SignedOut(rebind = true)
                } else {
                    _state.value = AuthGateState.SignedOut(error = ORIGINAL_ACCOUNT_REQUIRED)
                    ignoreFailure { container.authClient.logout(result.sessionToken) }
                }
                return
            }
            finishSignIn(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendAuthClient.AuthHttpException) {
            val receipt = e.waitlist
            if (e.statusCode == 403 && receipt != null && (waiting == null || waiting.accountId == receipt.accountId)) {
                try {
                    container.settings.saveWaitlist(receipt)
                    _state.value = AuthGateState.SignedOut(waitlist = receipt)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {
                    _state.value = AuthGateState.SignedOut(waitlist = receipt, error = "Couldn't save your place locally. Check again.")
                }
                return
            }
            val message = when {
                e.errorCode == "waitlist_account_mismatch" -> "Choose the Google account already on the waitlist."
                else -> when (e.statusCode) {
                403 -> "This Google account is disabled for Ahaarly."
                401 -> if (afterTerms) "Your sign-in timed out. Sign in again." else "Couldn't verify your Google account. Use a verified Google account and try again."
                409 -> "The account status changed. Sign in again to check its current status."
                429 -> e.retryMessage()
                BackendAuthClient.UPDATE_REQUIRED -> "Update required"
                else -> "Ahaarly sign-in service is temporarily unavailable. Try again shortly."
                }
            }
            _state.value = AuthGateState.SignedOut(error = if (e.deletion == null) message else null, deletion = e.deletion,
                waitlist = waiting)
        } catch (_: Exception) {
            if (waiting != null) _state.value = AuthGateState.SignedOut(
                error = "Couldn't check your place. Check your connection and try again.", waitlist = waiting)
            else clearLocalSession("Couldn't reach Ahaarly to verify your sign-in. Check your internet connection and try again.")
        }
    }

    private suspend fun finishSignIn(result: GoogleSignInResult) {
        val account = SignedInAccount.from(result.user)
        container.sessions.save(result.sessionToken)
        container.settings.saveAccount(account, System.currentTimeMillis(), verifiedSignIn = true)
        if (hydrateLocalSettings(result.user)) container.settings.queueProfileSync()
        _state.value = AuthGateState.SignedIn(account)
        container.telemetry.recordOnboarding("signed_in")
        syncLocalProfile()
    }

    fun confirmRebind() {
        val result = pendingRebind ?: return
        val current = _state.value as? AuthGateState.SignedOut ?: return
        if (current.busy || !current.rebind) return
        _state.value = current.copy(busy = true, error = null, recoveryOperation = RecoveryOperation.REBIND)
        viewModelScope.launch {
            try {
                if (container.settings.claimLocalLibrary(result.user.id, result.user.googleSubjectHash, rebind = true)) {
                    finishSignIn(result)
                } else {
                    ignoreFailure { container.authClient.logout(result.sessionToken) }
                    _state.value = AuthGateState.SignedOut(error = ORIGINAL_ACCOUNT_REQUIRED)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { clearLocalSession("Couldn't reconnect this phone's data. Sign in again.") }
            finally { pendingRebind = null }
        }
    }

    fun dismissDeletionGate() {
        val current = _state.value as? AuthGateState.SignedOut ?: return
        if (current.busy || (current.deletion == null && !current.rebind)) return
        val result = pendingRebind
        pendingRebind = null
        _state.value = AuthGateState.SignedOut()
        if (result != null) viewModelScope.launch { ignoreFailure { container.authClient.logout(result.sessionToken) } }
    }

    fun openDeletionConfirmation() {
        val current = _state.value as? AuthGateState.SignedIn ?: return
        if (current.accountActionBusy) return
        _state.value = current.copy(deletionRequest = current.deletionRequest.open())
    }

    fun dismissDeletionConfirmation() {
        val current = _state.value as? AuthGateState.SignedIn ?: return
        _state.value = current.copy(deletionRequest = current.deletionRequest.dismiss())
    }

    fun requestDeletion() {
        val current = _state.value as? AuthGateState.SignedIn ?: return
        val started = current.deletionRequest.start(current.signingOut)
        if (started == current.deletionRequest) return
        val submitting = current.copy(deletionRequest = started)
        _state.value = submitting
        viewModelScope.launch {
            sessionChanges.withLock {
                var submissionStarted = false
                try {
                    val session = container.sessions.useSaved() ?: error("No session")
                    // Preserve a verified subject binding before revoking the session.
                    if (current.account.googleSubjectHash == null) {
                        val remote = container.authClient.fetchMe(session)
                        check(remote.id == current.account.id)
                        check(container.settings.claimLocalLibrary(remote.id, remote.googleSubjectHash))
                    }
                    submissionStarted = true
                    when (val result = submitDeletionWithRecovery(
                        markPending = { container.settings.setDeletionCheckRequired(true) },
                        clearRejected = { container.settings.setDeletionCheckRequired(false) },
                        submit = { container.authClient.requestDeletion(session) },
                    )) {
                        is DeletionSubmission.Accepted -> {
                            runCatching { container.backup.clearUndo() } // BK-31
                            clearLocalSession(null)
                            _state.value = AuthGateState.SignedOut(deletion = DeletionNotice(
                                error = "deletion_pending", reference = result.receipt.reference,
                                requestedAt = result.receipt.requestedAt))
                        }
                        DeletionSubmission.Rejected -> _state.value = submitting.copy(deletionRequest = started.fail())
                        DeletionSubmission.Verify -> clearLocalSession(DELETION_CHECK_MESSAGE)
                    }
                } catch (e: CancellationException) {
                    if (submissionStarted) withContext(NonCancellable) { clearLocalSession(DELETION_CHECK_MESSAGE) }
                    else _state.value = submitting.copy(deletionRequest = started.fail())
                    throw e
                } catch (e: BackendAuthClient.AuthHttpException) {
                    if (submissionStarted || AuthPolicy.isAuthoritativeSignOutStatus(e.statusCode)) {
                        clearLocalSession(DELETION_CHECK_MESSAGE)
                    } else _state.value = submitting.copy(deletionRequest = started.fail())
                } catch (_: Exception) {
                    if (submissionStarted) clearLocalSession(DELETION_CHECK_MESSAGE)
                    else _state.value = submitting.copy(deletionRequest = started.fail())
                }
            }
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

    /** QR-13: a failed account check waits longer each time instead of running on every return to the app. */
    private val accountPace = com.piyushdoorwar.ahaarly.core.time.RefreshPace()

    private suspend fun refreshIfDue() {
        if (!refreshMutex.tryLock()) return
        var requested: String? = null
        try {
            val prefs = container.settings.values.first()
            val now = System.currentTimeMillis()
            if (!AuthPolicy.isRefreshDue(prefs.accountCheckedAt, now) || !accountPace.due(ACCOUNT)) return
            val token = runCatching { container.sessions.useSaved() }.getOrNull() ?: return
            requested = token
            val remote = container.authClient.fetchMe(token)
            accountPace.answered(ACCOUNT)
            sessionChanges.withLock {
                val current = matchingSession(token) ?: return@withLock
                val updatedAccount = SignedInAccount.from(remote)
                if (updatedAccount.id != current.account.id) return@withLock
                container.settings.claimLocalLibrary(updatedAccount.id, updatedAccount.googleSubjectHash)
                container.settings.saveAccount(updatedAccount, System.currentTimeMillis())
                hydrateLocalSettings(remote)
                _state.value = current.copy(account = updatedAccount)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendAuthClient.AuthHttpException) {
            accountPace.failed(ACCOUNT)
            if (AuthPolicy.isAuthoritativeSignOutStatus(e.statusCode)) {
                // Reject the token that was actually refused, so a newer session is never signed out by it.
                requested?.let { rejectSession(e.statusCode, it) }
            }
        } catch (_: Exception) {
            // GA-06: offline or transient errors keep the user signed in.
            accountPace.failed(ACCOUNT)
        } finally {
            refreshMutex.unlock()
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
            if (prefs.hostedAiIntroSeen) add(AuthConfig.NOTICE_HOSTED_AI)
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
                rejectCurrentSession(status, rejectedSession,
                    currentToken = { rejectedSession.takeIf { matchingSession(rejectedSession) != null } },
                    signOut = { clearLocalSession(it) })
            }
        }
    }

    private suspend fun matchingSession(expected: String): AuthGateState.SignedIn? {
        val current = _state.value as? AuthGateState.SignedIn ?: return null
        return current.takeIf { !it.accountActionBusy && container.sessions.useSaved() == expected }
    }

    fun signOut() {
        val current = _state.value
        if (current !is AuthGateState.SignedIn || current.accountActionBusy || current.deletionRequest.dialogOpen) return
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

    fun openSignOutEverywhere() {
        val current = _state.value as? AuthGateState.SignedIn ?: return
        if (current.accountActionBusy) return
        _state.value = current.copy(everywhere = current.everywhere.open())
    }

    fun dismissSignOutEverywhere() {
        val current = _state.value as? AuthGateState.SignedIn ?: return
        _state.value = current.copy(everywhere = current.everywhere.dismiss())
    }

    /** GA-13: this phone leaves only when the server has signed out all of them. */
    fun signOutEverywhere() {
        val current = _state.value as? AuthGateState.SignedIn ?: return
        if (current.accountActionBusy) return
        val started = current.everywhere.start()
        if (started == current.everywhere) return
        val asking = current.copy(everywhere = started)
        _state.value = asking
        viewModelScope.launch {
            sessionChanges.withLock {
                try {
                    container.authClient.logoutEverywhere(container.sessions.useSaved() ?: error("No session"))
                    clearLocalSession(error = null)
                } catch (e: CancellationException) {
                    _state.value = asking.copy(everywhere = started.fail())
                    throw e
                } catch (e: BackendAuthClient.AuthHttpException) {
                    if (SignOutEverywhereFeedback.signsOutHere(e.statusCode)) clearLocalSession(null)
                    else _state.value = asking.copy(everywhere = started.fail(e.retryMessage().takeIf { e.statusCode == 429 }))
                } catch (_: Exception) {
                    _state.value = asking.copy(everywhere = started.fail())
                }
            }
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
        clearAuthenticationState(
            clearSession = { container.sessions.clear() },
            clearAccount = { container.settings.clearAccount() },
        )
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

private const val ACCOUNT = "account"
private const val ORIGINAL_ACCOUNT_REQUIRED = "Sign in with the Google account you first used on this device. " +
    "To use another account, sign in with the original one and erase this phone's data in Settings."
