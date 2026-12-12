package com.piyushdoorwar.ahaarly.ui.settings

/** BK-16a, LK-19: do not lose the action or its account while Drive work is pending. */
enum class DriveDestructiveAction(
    val title: String, val confirmLabel: String, val progress: String, val success: String, val failure: String,
) {
    DISCONNECT("Disconnect Google Drive?", "Disconnect", "Disconnecting Google Drive…",
        "Google Drive disconnected.", "Couldn't finish disconnecting Google Drive. Automatic backups may be paused. Try again."),
    DELETE_BACKUPS("Delete backups from Drive?", "Delete backups", "Deleting Drive backups…",
        "Drive backups deleted.", "Couldn't finish deleting Drive backups. Some cloud copies may already be deleted. Your local data is unchanged. Try again."),
}

data class DriveActionFeedback(
    val accountId: String,
    val action: DriveDestructiveAction,
    val busy: Boolean = false,
    val error: String? = null,
) {
    fun start(currentAccountId: String) = if (busy || accountId != currentAccountId) this
        else copy(busy = true, error = null)
    fun fail() = if (!busy) this else copy(busy = false, error = action.failure)
}
