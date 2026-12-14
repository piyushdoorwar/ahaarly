package com.piyushdoorwar.ahaarly.ui.update

import com.piyushdoorwar.ahaarly.core.update.LatestRelease

sealed interface UpdateUiState {
    val release: LatestRelease?

    data object Hidden : UpdateUiState { override val release = null }
    data class Available(override val release: LatestRelease) : UpdateUiState
    data class NeedsPermission(override val release: LatestRelease) : UpdateUiState
    data class Downloading(override val release: LatestRelease, val progress: Float) : UpdateUiState
    data class Installing(override val release: LatestRelease) : UpdateUiState
    data class Failed(override val release: LatestRelease, val message: String, val canRetry: Boolean = true) : UpdateUiState
}

data class UpdateAbout(
    val version: String,
    /** The last saved value of the automatic check preference (LK-31). */
    val automatic: Boolean = true,
    val checking: Boolean = false,
    val status: String = "No update checked yet",
    val savingAutomatic: Boolean = false,
    val automaticError: String? = null,
) {
    /**
     * LK-31: starts saving the automatic check preference, or returns null when a save is
     * already running or nothing would change. The switch keeps showing [automatic] until
     * the write is acknowledged.
     */
    fun startAutomatic(enabled: Boolean): UpdateAbout? =
        if (savingAutomatic || enabled == automatic) null
        else copy(savingAutomatic = true, automaticError = null)

    /** LK-31: a saved value becomes the switch state; a failure keeps the last saved value. */
    fun finishAutomatic(enabled: Boolean, saved: Boolean): UpdateAbout =
        if (saved) copy(automatic = enabled, savingAutomatic = false, automaticError = null)
        else copy(savingAutomatic = false, automaticError = AUTOMATIC_SAVE_FAILED)

    companion object {
        const val AUTOMATIC_SAVE_FAILED = "Couldn't save automatic checks. Try again."
    }
}
