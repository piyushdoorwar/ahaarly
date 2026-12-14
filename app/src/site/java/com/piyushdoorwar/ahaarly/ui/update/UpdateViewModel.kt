package com.piyushdoorwar.ahaarly.ui.update

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.update.AppVersion
import com.piyushdoorwar.ahaarly.core.update.LatestRelease
import com.piyushdoorwar.ahaarly.core.update.UpdatePolicy
import com.piyushdoorwar.ahaarly.core.update.InstallOutcome
import com.piyushdoorwar.ahaarly.data.update.ApkInstaller
import com.piyushdoorwar.ahaarly.data.update.InstallEvents
import com.piyushdoorwar.ahaarly.data.update.UpdateClient
import com.piyushdoorwar.ahaarly.data.update.UpdateStore
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import android.os.SystemClock
import com.piyushdoorwar.ahaarly.ui.components.refreshProgressRemainingMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** UP-01..UP-07: daily check, banner state, download, verify, install. */
class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    val supportsSelfUpdate = true
    private val container = (app as AhaarlyApp).container
    private val telemetry = container.telemetry
    private val installed = container.versionName
    private val backendVersion = container.backendVersion
    val required = backendVersion.required.stateIn(viewModelScope, SharingStarted.Eagerly, backendVersion.currentRequirement())
    private val client = UpdateClient(userAgent = "Ahaarly/${installed ?: "unknown"}")
    private val store = UpdateStore(app)
    private val installer = ApkInstaller(app)

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Hidden)
    val state: StateFlow<UpdateUiState> = combine(_state, required) { update, requirement ->
        if (update.release?.let { requirement?.accepts(it.appVersion) == false } == true) UpdateUiState.Hidden
        else update
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UpdateUiState.Hidden)
    private val dismissed = MutableStateFlow<AppVersion?>(null)
    val banner = combine(state, dismissed) { update, version ->
        if (version != null && update.release?.appVersion == version) UpdateUiState.Hidden else update
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UpdateUiState.Hidden)

    private val _about = MutableStateFlow(UpdateAbout(version = installed ?: "Unknown version"))
    val about: StateFlow<UpdateAbout> = _about.asStateFlow()

    init {
        ApkInstaller.clearDownloads(app)
        // UP-04a: the installer's answer replaces "Confirm the update in the Android prompt".
        viewModelScope.launch {
            InstallEvents.outcome.collect { outcome ->
                val installing = _state.value as? UpdateUiState.Installing ?: return@collect
                when (outcome) {
                    InstallOutcome.Succeeded -> {
                        telemetry.recordFeature("update_action", "update", detail = "installed")
                        _state.value = UpdateUiState.Hidden
                    }
                    is InstallOutcome.Failed -> {
                        val detail = if (outcome.message == "Update cancelled") "cancelled" else "failed"
                        telemetry.recordFeature("update_action", "update", detail = detail)
                        _state.value = UpdateUiState.Failed(installing.release, outcome.message, outcome.canRetry)
                    }
                    null -> return@collect
                }
                InstallEvents.consume()
            }
        }
    }

    private fun refresh(manual: Boolean = false) {
        if (_about.value.checking) return
        _about.value = _about.value.copy(checking = true)
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            var failure = false
            try {
                val auto = store.automatic()
                if (dismissed.value == null) {
                    val stored = AppVersion.parse(store.dismissedVersion())
                    dismissed.compareAndSet(null, stored)
                }
                val now = Instant.now()
                var release = store.cachedManifest()?.let(LatestRelease::parse)
                if (manual || (auto && UpdatePolicy.isCheckDue(store.lastCheck(), now))) {
                    store.recordAttempt(now)
                    try {
                        val fresh = client.fetchLatest() ?: error("Invalid release manifest")
                        store.recordCheck(now, manifestJson(fresh))
                        release = fresh
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failure = true
                    }
                }
                val current = installed?.let(AppVersion::parse)
                backendVersion.readManifest(release?.minimumVersion)
                val requirement = backendVersion.currentRequirement()
                val isNewer = release != null && UpdatePolicy.isInstallable(installed, release.appVersion) &&
                    requirement?.accepts(release.appVersion) != false
                val status = when {
                    failure && manual -> "Couldn't check for updates. Try again."
                    requirement != null && !isNewer -> "Update required. A compatible download is unavailable."
                    release == null -> "No update checked yet"
                    current == null -> "Latest published version is ${release.version}"
                    isNewer -> "Ahaarly ${release.version} is available"
                    else -> "Ahaarly is up to date"
                }
                // LK-31: a save in progress owns the switch value until it finishes.
                _about.value = _about.value.let { it.copy(automatic = if (it.savingAutomatic) it.automatic else auto, status = status) }
                val update = _state.value
                val newerThanFailed = update is UpdateUiState.Failed && release != null &&
                    release.appVersion > update.release.appVersion
                if (update is UpdateUiState.Hidden || update is UpdateUiState.Available || newerThanFailed) {
                    _state.value = if (release != null && isNewer) {
                        if (update !is UpdateUiState.Available || update.release.appVersion != release.appVersion) {
                            telemetry.recordFeature("update_action", "update", detail = "available")
                        }
                        UpdateUiState.Available(release)
                    } else UpdateUiState.Hidden
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (manual) _about.value = _about.value.copy(status = "Couldn't check for updates. Try again.")
            } finally {
                try {
                    if (manual) delay(refreshProgressRemainingMillis(SystemClock.elapsedRealtime() - startedAt))
                } finally {
                    _about.value = _about.value.copy(checking = false)
                }
            }
        }
    }

    fun checkManually() = refresh(manual = true)

    /** LK-31: the switch moves only after the preference is saved; a failure keeps the saved value. */
    fun setAutomatic(enabled: Boolean) {
        _about.value = _about.value.startAutomatic(enabled) ?: return
        viewModelScope.launch {
            val saved = try {
                store.setAutomatic(enabled)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            _about.value = _about.value.finishAutomatic(enabled, saved)
            if (saved && enabled) refresh()
        }
    }

    fun later() {
        val r = _state.value.release ?: return
        dismissed.value = r.appVersion
        viewModelScope.launch { store.dismiss(r.version) }
    }

    fun update() {
        val r = when (val update = _state.value) {
            is UpdateUiState.Available -> update.release
            is UpdateUiState.NeedsPermission -> update.release
            is UpdateUiState.Failed -> update.release.takeIf { update.canRetry } ?: return
            else -> return
        }
        if (backendVersion.currentRequirement()?.accepts(r.appVersion) == false) {
            checkManually()
            return
        }
        if (!installer.canInstall()) {
            _state.value = UpdateUiState.NeedsPermission(r)
            return
        }
        _state.value = UpdateUiState.Downloading(r, 0f)
        viewModelScope.launch {
            val apk = File(ApkInstaller.updatesDir(getApplication()), "ahaarly-${r.version}.apk")
            try {
                client.downloadApk(r, apk) { p -> _state.value = UpdateUiState.Downloading(r, p.coerceIn(0f, 1f)) }
                if (backendVersion.currentRequirement()?.accepts(r.appVersion) == false) {
                    apk.delete()
                    _state.value = UpdateUiState.Hidden
                    return@launch
                }
                InstallEvents.consume()
                _state.value = UpdateUiState.Installing(r)
                installer.install(apk)
            } catch (e: UpdateClient.IntegrityException) {
                telemetry.recordFeature("update_action", "update", detail = "failed")
                telemetry.recordError("update_error", "update", e, errorCodeOverride = "hash_mismatch")
                _state.value = UpdateUiState.Failed(r, "Download was corrupted, try again")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                telemetry.recordFeature("update_action", "update", detail = "failed")
                telemetry.recordError("update_error", "update", e, httpStatus = (e as? UpdateClient.HttpFailure)?.status)
                val message = when {
                    _state.value is UpdateUiState.Installing -> "Update could not be installed"
                    e is UpdateClient.HttpFailure -> "Download is temporarily unavailable. Try again."
                    else -> "Download failed, check your connection"
                }
                _state.value = UpdateUiState.Failed(r, message)
            }
        }
    }

    fun permissionSettingsIntent() = installer.unknownSourcesSettingsIntent()

    /** Back from the "Install unknown apps" screen: continue if it was allowed. */
    fun onResume() {
        val s = _state.value
        if (s is UpdateUiState.NeedsPermission && installer.canInstall()) update()
        refresh()
    }

    private fun manifestJson(r: LatestRelease) =
        kotlinx.serialization.json.Json.encodeToString(LatestRelease.serializer(), r)
}
