package com.piyushdoorwar.ahaarly.ui.auth

import com.piyushdoorwar.ahaarly.core.auth.DeletionReceipt
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import kotlinx.coroutines.CancellationException

internal const val DELETION_CHECK_MESSAGE =
    "Sign in with Google to check your account deletion request. Your local data remains on this phone."

internal sealed interface DeletionSubmission {
    data class Accepted(val receipt: DeletionReceipt) : DeletionSubmission
    data object Rejected : DeletionSubmission
    data object Verify : DeletionSubmission
}

/** GA-L2a / RSI-05: one explicit submission, no transport replay. The durable marker
 * precedes the POST and survives both credential cleanup and interruption. Clear it
 * only after a known rejection or verified sign-in under the existing library guard.
 * A missing/malformed receipt or ambiguous error is not proof of rejection. */
internal suspend fun submitDeletionWithRecovery(
    markPending: suspend () -> Unit,
    clearRejected: suspend () -> Unit,
    submit: suspend () -> DeletionReceipt,
): DeletionSubmission {
    try {
        markPending()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Failed persistence could itself be ambiguous. Do not dispatch.
        return DeletionSubmission.Verify
    }
    return try {
        val receipt = submit()
        if (receipt.reference.isBlank() || receipt.requestedAt.isBlank()) DeletionSubmission.Verify
        else DeletionSubmission.Accepted(receipt)
    } catch (e: CancellationException) {
        throw e
    } catch (e: BackendAuthClient.AuthHttpException) {
        // These endpoint guards reject before mutation. Session errors, unexpected
        // statuses and 5xx may follow a commit; verification is the safe fallback.
        if (e.statusCode !in setOf(429, BackendAuthClient.UPDATE_REQUIRED)) DeletionSubmission.Verify
        else try {
            clearRejected()
            DeletionSubmission.Rejected
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            DeletionSubmission.Verify
        }
    } catch (_: Exception) {
        DeletionSubmission.Verify
    }
}
