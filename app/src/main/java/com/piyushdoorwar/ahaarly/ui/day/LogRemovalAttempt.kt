package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.StaleLogRemoval
import kotlinx.coroutines.CancellationException

/** FL-17 / LK-19: immutable reviewed snapshots and a retryable pre-commit state. */
internal data class LogRemovalAttempt(
    val entry: FoodEntry,
    val linked: DrinkEntry?,
    val removing: Boolean = false,
    val error: String? = null,
    val stale: Boolean = false,
) {
    val canConfirm get() = !removing && !stale
    fun begin(id: String): LogRemovalAttempt? =
        if (id != entry.id || !canConfirm) null else copy(removing = true, error = null)
    fun canDismiss(id: String) = id == entry.id && !removing
    fun failed(message: String, stale: Boolean) = copy(removing = false, error = message, stale = stale)
}

/** The local commit is the UI success boundary; remote errors must not reopen the review. */
internal suspend fun executeLogRemoval(
    onCommitted: () -> Unit,
    onLocalFailure: (String, Boolean) -> Unit,
    onSyncFailure: (String) -> Unit,
    remove: suspend (() -> Unit) -> String?,
) {
    var committed = false
    try {
        val error = remove {
            committed = true
            onCommitted()
        }
        check(committed)
        if (error != null) onSyncFailure("Removed from food log. $error. Retry removal if needed.")
    } catch (e: CancellationException) {
        if (!committed) onLocalFailure("Removal interrupted. Cancel and reopen to check the current entry.", true)
        throw e
    } catch (e: Exception) {
        if (committed) onSyncFailure("Removed from food log. Health Connect removal may be pending.")
        else if (e is StaleLogRemoval) onLocalFailure("This entry or linked drink changed. Cancel and reopen it.", true)
        else onLocalFailure(com.piyushdoorwar.ahaarly.core.storage.StorageSpace.saveFailure(e, "Couldn't remove the entry on this device. Try again."), false)
    }
}
