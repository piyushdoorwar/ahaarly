package com.piyushdoorwar.ahaarly.data.backup

internal class RestoreNeedsRecovery(cause: Throwable? = null) : IllegalStateException("Finish the pending restore before continuing.", cause)
internal class RestorePreviewExpired(message: String) : IllegalStateException(message)
internal class RestoreReviewChanged(val preview: BackupPreview) : IllegalStateException("The number of local entries affected changed. Review the updated counts.")

/**
 * BK-05a: staged files belong to the inspected preview until Room commits. If commit
 * status is uncertain, preserve installed files and use the durable recovery marker.
 * Never rerun replacement after a possible commit.
 */
internal suspend fun completeRestoreAttempt(
    hasPending: suspend () -> Boolean,
    rollbackFiles: () -> Unit,
    discardStaging: () -> Unit,
    finish: suspend () -> Unit,
    install: suspend () -> Unit,
) {
    try {
        install()
    } catch (error: Exception) {
        val pending = try { hasPending() } catch (_: Exception) { null }
        if (pending != false) {
            runCatching { discardStaging() }
            throw RestoreNeedsRecovery(error)
        }
        runCatching { rollbackFiles() }
        throw error
    }
    runCatching { discardStaging() }
    try {
        finish()
    } catch (error: Exception) {
        throw RestoreNeedsRecovery(error)
    }
}
