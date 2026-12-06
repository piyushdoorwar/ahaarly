package com.piyushdoorwar.ahaarly.ui.update

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.core.update.LatestRelease
import com.piyushdoorwar.ahaarly.core.update.UpdatePolicy
import com.piyushdoorwar.ahaarly.core.update.InstallOutcome
import com.piyushdoorwar.ahaarly.data.update.ApkInstaller
import com.piyushdoorwar.ahaarly.data.update.InstallEvents
import com.piyushdoorwar.ahaarly.data.update.UpdateClient
import com.piyushdoorwar.ahaarly.data.update.UpdateStore
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface UpdateUiState {
    data object Hidden : UpdateUiState
    data class Available(val release: LatestRelease) : UpdateUiState
    data class NeedsPermission(val release: LatestRelease) : UpdateUiState
    data class Downloading(val release: LatestRelease, val progress: Float) : UpdateUiState
    data class Installing(val release: LatestRelease) : UpdateUiState
    data class Failed(val release: LatestRelease, val message: String, val canRetry: Boolean = true) : UpdateUiState
}

/** UP-01..UP-06: daily check, banner state, download, verify, install. */
class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val installed: String? = runCatching {
        app.packageManager.getPackageInfo(app.packageName, 0).versionName
    }.getOrNull()
    private val client = UpdateClient(userAgent = "Ahaarly/${installed ?: "unknown"}")
    private val store = UpdateStore(app)
    private val installer = ApkInstaller(app)

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Hidden)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    init {
        ApkInstaller.clearDownloads(app)
        viewModelScope.launch { refresh() }
        // UP-04a: the installer's answer replaces "Confirm the update in the Android prompt".
        viewModelScope.launch {
            InstallEvents.outcome.collect { outcome ->
                val s = _state.value
                if (outcome is InstallOutcome.Failed && s is UpdateUiState.Installing) {
                    _state.value = UpdateUiState.Failed(s.release, outcome.message, outcome.canRetry)
                    InstallEvents.consume()
                }
            }
        }
    }

    private suspend fun refresh() {
        val now = Instant.now()
        var release = store.cachedManifest()?.let(LatestRelease::parse)
        if (UpdatePolicy.isCheckDue(store.lastCheck(), now)) {
            // UP-01: failures are silent; keep showing what we knew.
            runCatching { client.fetchLatest() }.onSuccess { fresh ->
                store.recordCheck(now, fresh?.let { manifestJson(it) })
                release = fresh
            }
        }
        val r = release ?: return
        if (UpdatePolicy.shouldOffer(installed, r.appVersion, store.dismissedVersion())) {
            _state.value = UpdateUiState.Available(r)
        }
    }

    fun later() {
        val r = currentRelease() ?: return
        _state.value = UpdateUiState.Hidden
        viewModelScope.launch { store.dismiss(r.version) }
    }

    fun update() {
        val r = currentRelease() ?: return
        if (!installer.canInstall()) {
            _state.value = UpdateUiState.NeedsPermission(r)
            return
        }
        viewModelScope.launch {
            val apk = File(ApkInstaller.updatesDir(getApplication()), "ahaarly-${r.version}.apk")
            try {
                _state.value = UpdateUiState.Downloading(r, 0f)
                client.downloadApk(r, apk) { p -> _state.value = UpdateUiState.Downloading(r, p.coerceIn(0f, 1f)) }
                InstallEvents.consume()
                _state.value = UpdateUiState.Installing(r)
                installer.install(apk)
            } catch (e: UpdateClient.UpdateException) {
                _state.value = UpdateUiState.Failed(r, "Download was corrupted, try again")
            } catch (e: Exception) {
                _state.value = UpdateUiState.Failed(r, "Download failed, check your connection")
            }
        }
    }

    fun permissionSettingsIntent() = installer.unknownSourcesSettingsIntent()

    /** Back from the "Install unknown apps" screen: continue if it was allowed. */
    fun onResume() {
        val s = _state.value
        if (s is UpdateUiState.NeedsPermission && installer.canInstall()) update()
    }

    private fun currentRelease(): LatestRelease? = when (val s = _state.value) {
        is UpdateUiState.Available -> s.release
        is UpdateUiState.NeedsPermission -> s.release
        is UpdateUiState.Failed -> s.release
        is UpdateUiState.Installing -> s.release
        else -> null
    }

    private fun manifestJson(r: LatestRelease) =
        kotlinx.serialization.json.Json.encodeToString(LatestRelease.serializer(), r)
}
