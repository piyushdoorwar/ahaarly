package com.piyushdoorwar.ahaarly.ui.settings

/** ST-05b, LK-19: distinguish encrypted key removal from model-cache cleanup. */
data class KeyRemovalFeedback(
    val dialogOpen: Boolean = false,
    val busy: Boolean = false,
    val keyDeleted: Boolean = false,
    val error: String? = null,
    val completed: Boolean = false,
) {
    fun open() = if (dialogOpen) this else if (keyDeleted && !completed)
        copy(dialogOpen = true) else KeyRemovalFeedback(dialogOpen = true)

    fun dismiss() = when {
        busy -> this
        keyDeleted && !completed -> copy(dialogOpen = false)
        else -> KeyRemovalFeedback()
    }

    fun start() = if (!dialogOpen || busy) this else copy(busy = true, error = null)
    fun deleted() = if (busy) copy(keyDeleted = true) else this
    fun fail() = if (!busy) this else copy(busy = false, error = if (keyDeleted)
        "Key removed, but cached models couldn't be cleared. Try again."
        else "Couldn't remove the encrypted API key. Try again.")
    fun succeed() = if (busy && keyDeleted) KeyRemovalFeedback(keyDeleted = true, completed = true) else this
}
