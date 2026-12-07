package com.piyushdoorwar.ahaarly.data.drive

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** BK-09 / BK-17: get short-lived access from Play services when needed. */
internal class DriveAuthorization(private val context: Context) {
    private val client get() = Identity.getAuthorizationClient(context)

    fun available() = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    suspend fun request(email: String): AuthorizationResult = client.authorize(
        AuthorizationRequest.builder().setRequestedScopes(scopes)
            .setAccount(Account(email, "com.google")).build(),
    ).awaitResult()

    fun result(intent: Intent): AuthorizationResult = client.getAuthorizationResultFromIntent(intent)

    fun access(result: AuthorizationResult, email: String): String {
        if (result.hasResolution() || DRIVE_FILE !in result.grantedScopes) throw DriveFailure.ACCESS
        @Suppress("DEPRECATION")
        val authorizedEmail = result.toGoogleSignInAccount()?.email
        if (authorizedEmail != null && !authorizedEmail.equals(email, ignoreCase = true)) throw DriveFailure.ACCESS
        return result.accessToken?.takeIf(String::isNotBlank) ?: throw DriveFailure.ACCESS
    }

    suspend fun revoke(email: String) {
        client.revokeAccess(RevokeAccessRequest.builder()
            .setAccount(Account(email, "com.google")).setScopes(scopes).build()).awaitResult()
    }

    private companion object {
        const val DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
        val scopes = listOf(Scope(DRIVE_FILE))
    }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        if (task.isCanceled) continuation.cancel()
        else if (task.isSuccessful) continuation.resume(task.result)
        else continuation.resumeWithException(task.exception ?: DriveFailure.UNAVAILABLE)
    }
}
