package com.piyushdoorwar.ahaarly.ui.day

import kotlinx.coroutines.CancellationException

/** MN-03 / LK-19: hold the editor until its local write completes. */
internal data class RenameChatState(
    val name: String,
    val suggesting: Boolean = false,
    val saving: Boolean = false,
    val problem: String? = null,
) {
    val busy get() = suggesting || saving
    val canSave get() = !busy && name.isNotBlank()
    /** LK-27: why Save is off when the user can fix it; busy states show their own progress. */
    val saveBlocker: String? get() = if (!busy && name.isBlank()) BLANK_TITLE else null

    fun edit(value: String) = if (busy) this else copy(name = value, problem = null)
    fun beginSuggestion() = if (busy) this else copy(suggesting = true, problem = null)
    fun finishSuggestion(title: String?, error: String?) =
        if (!suggesting) this else copy(name = title ?: name, suggesting = false, problem = error)
    fun beginSave() = if (canSave) copy(saving = true, problem = null) else this
    fun saveFailed(error: String) = if (saving) copy(saving = false, problem = error) else this
}

internal const val BLANK_TITLE = "Enter a title."

/** Null is success; one changed row proves the title was persisted. */
internal suspend fun persistChatTitle(name: String, update: suspend (String) -> Int): String? {
    val title = name.trim().take(80)
    if (title.isBlank()) return BLANK_TITLE
    return try {
        if (update(title) == 1) null else "This chat is no longer available. Cancel or try again."
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        "Couldn't save the title. Try again."
    }
}
