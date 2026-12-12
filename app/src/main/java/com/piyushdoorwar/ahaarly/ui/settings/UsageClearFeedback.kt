package com.piyushdoorwar.ahaarly.ui.settings

/** UL-05a, LK-19: keep the confirmation until the local delete has committed. */
data class UsageClearFeedback(
    val dialogOpen: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val cleared: Boolean = false,
) {
    fun open() = if (dialogOpen) this else UsageClearFeedback(dialogOpen = true)
    fun dismiss() = if (busy) this else UsageClearFeedback()
    fun start() = if (!dialogOpen || busy) this else copy(busy = true, error = null, cleared = false)
    fun fail() = if (!busy) this else copy(busy = false, error = "Couldn't clear the usage log. Try again.")
    fun succeed() = if (!busy) this else UsageClearFeedback(cleared = true)
}
