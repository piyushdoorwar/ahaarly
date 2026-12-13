package com.piyushdoorwar.ahaarly.ui.auth

import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import kotlinx.coroutines.CancellationException

/** GA-03/GA-06/RL-26: invoke under the session-change lock. A late response
 * from an old token must not sign out a newer session. */
internal suspend fun rejectCurrentSession(
    status: Int,
    rejectedToken: String,
    currentToken: suspend () -> String?,
    signOut: suspend (String) -> Unit,
): Boolean {
    if (!AuthPolicy.isAuthoritativeSignOutStatus(status) || currentToken() != rejectedToken) return false
    signOut(if (status == 403) "Your Ahaarly account access was disabled."
        else "Your session expired. Sign in with Google again to continue.")
    return true
}

/** Clear authentication only. Local library ownership, profile, logs, chat,
 * Health Connect records and BYOK are not part of this operation. */
internal suspend fun clearAuthenticationState(
    clearSession: suspend () -> Unit,
    clearAccount: suspend () -> Unit,
) {
    for (clear in listOf(clearSession, clearAccount)) {
        try { clear() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* Still attempt the other credential store. */ }
    }
}
