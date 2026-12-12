package com.piyushdoorwar.ahaarly.ui.auth

/** GA-L2a, LK-19: local confirmation state, independent of sign-out and the server receipt. */
data class DeletionRequestFeedback(
    val dialogOpen: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
) {
    fun open() = if (dialogOpen) this else DeletionRequestFeedback(dialogOpen = true)
    fun dismiss() = if (busy) this else DeletionRequestFeedback()
    fun start(signingOut: Boolean) = if (signingOut || !dialogOpen || busy) this
        else copy(busy = true, error = null)
    fun fail() = if (!busy) this else copy(busy = false,
        error = "Couldn't submit the request. Try again, or use the deletion page.")
}
