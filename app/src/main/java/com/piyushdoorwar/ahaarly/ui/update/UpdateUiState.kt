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
    val automatic: Boolean = true,
    val checking: Boolean = false,
    val status: String = "No update checked yet",
)

