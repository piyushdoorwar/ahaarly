package com.piyushdoorwar.ahaarly.data.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.piyushdoorwar.ahaarly.core.auth.AuthConfig
import kotlinx.coroutines.CancellationException

sealed interface GoogleIdTokenOutcome {
    data class Success(val idToken: String) : GoogleIdTokenOutcome
    data object Cancelled : GoogleIdTokenOutcome
    data class Failed(val message: String) : GoogleIdTokenOutcome
}

/** GA-05: obtains a Google ID token via Android Credential Manager without storing Google tokens. */
object GoogleCredentialHelper {
    suspend fun requestIdToken(
        activityContext: Context,
        authorizedOnly: Boolean = false,
        nonce: String? = null,
    ): GoogleIdTokenOutcome {
        val manager = CredentialManager.create(activityContext)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setServerClientId(AuthConfig.WEB_CLIENT_ID)
            .setFilterByAuthorizedAccounts(authorizedOnly)
            .setAutoSelectEnabled(authorizedOnly)
            .apply { if (!nonce.isNullOrBlank()) setNonce(nonce) }
            .build()
        val firstRequest = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val response = try {
            manager.getCredential(activityContext, firstRequest)
        } catch (_: GetCredentialCancellationException) {
            return GoogleIdTokenOutcome.Cancelled
        } catch (_: NoCredentialException) {
            if (authorizedOnly) return GoogleIdTokenOutcome.Cancelled
            val buttonOption = GetSignInWithGoogleOption.Builder(AuthConfig.WEB_CLIENT_ID)
                .apply { if (!nonce.isNullOrBlank()) setNonce(nonce) }
                .build()
            val fallbackRequest = GetCredentialRequest.Builder()
                .addCredentialOption(buttonOption)
                .build()
            try {
                manager.getCredential(activityContext, fallbackRequest)
            } catch (_: GetCredentialCancellationException) {
                return GoogleIdTokenOutcome.Cancelled
            } catch (_: NoCredentialException) {
                return GoogleIdTokenOutcome.Failed(
                    "Add a Google account in Android Settings to sign in to Ahaarly.",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return GoogleIdTokenOutcome.Failed(
                    "Google Sign-In is unavailable on this device. Check Google Play services and try again.",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return GoogleIdTokenOutcome.Failed(
                "Couldn't complete Google Sign-In. Check your connection and try again.",
            )
        }

        val credential = response.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val token = runCatching { GoogleIdTokenCredential.createFrom(credential.data).idToken }.getOrNull()
            if (!token.isNullOrBlank()) return GoogleIdTokenOutcome.Success(token)
        }
        return GoogleIdTokenOutcome.Failed("Google didn't return a valid account token. Please try again.")
    }
}
