package com.piyushdoorwar.ahaarly.core.update

import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

/**
 * UP-13: Google Play's in-app update answer in plain values, so the policy stays pure Kotlin.
 * The constants repeat the Play In-App Updates library's public values
 * (`UpdateAvailability`, `InstallStatus`, `AppUpdateType`, `ActivityResult`).
 */
data class PlayUpdateInfo(
    val availability: Int,
    val versionCode: Int,
    val flexibleAllowed: Boolean,
    val immediateAllowed: Boolean,
    val installStatus: Int = PlayInstall.UNKNOWN,
)

object PlayAvailability {
    const val UNKNOWN = 0
    const val NOT_AVAILABLE = 1
    const val AVAILABLE = 2
    const val IN_PROGRESS = 3
}

object PlayInstall {
    const val UNKNOWN = 0
    const val PENDING = 1
    const val DOWNLOADING = 2
    const val INSTALLING = 3
    const val INSTALLED = 4
    const val FAILED = 5
    const val CANCELED = 6
    const val DOWNLOADED = 11
}

object PlayUpdateType {
    const val FLEXIBLE = 0
    const val IMMEDIATE = 1
}

/** What the app does with Play's answer (UP-13 3, 4). */
enum class PlayUpdateRoute { FLEXIBLE, IMMEDIATE, LISTING, NONE }

/** The result of Play's consent or full-screen flow (Activity result codes). */
enum class PlayFlowResult {
    ACCEPTED, CANCELLED, FAILED;

    companion object {
        /** `Activity.RESULT_OK` is -1, `RESULT_CANCELED` 0, Play's `RESULT_IN_APP_UPDATE_FAILED` 1. */
        fun fromCode(code: Int): PlayFlowResult = when (code) {
            -1 -> ACCEPTED
            0 -> CANCELLED
            else -> FAILED
        }
    }
}

object PlayUpdatePolicy {
    val CHECK_INTERVAL: Duration = Duration.ofHours(24)

    /** UP-13 2: at most once every 24 hours; a clock moved back checks again. */
    fun isCheckDue(lastCheck: Instant?, now: Instant): Boolean =
        lastCheck == null || lastCheck.isAfter(now) || Duration.between(lastCheck, now) >= CHECK_INTERVAL

    /**
     * UP-13 3, 4: flexible by default; immediate only when the server requires an update (UP-10),
     * and the Play listing when Play cannot offer one then. Play's update priority never forces
     * an immediate update, so it is not an input here.
     */
    fun route(info: PlayUpdateInfo?, required: Boolean): PlayUpdateRoute {
        val newer = info != null && (info.availability == PlayAvailability.AVAILABLE ||
            info.availability == PlayAvailability.IN_PROGRESS)
        return when {
            required -> if (newer && info!!.immediateAllowed) PlayUpdateRoute.IMMEDIATE else PlayUpdateRoute.LISTING
            info != null && info.availability == PlayAvailability.AVAILABLE && info.flexibleAllowed -> PlayUpdateRoute.FLEXIBLE
            else -> PlayUpdateRoute.NONE
        }
    }

    /** UP-13 3: Later hides the banner for that version code; a newer one shows it again. */
    fun isDismissed(versionCode: Int, dismissedCode: Int?): Boolean = dismissedCode == versionCode
}

/** UP-13: one state behind the chat banner and Settings > About (both entry points show it). */
sealed interface PlayUpdateState {
    data object Idle : PlayUpdateState
    data class Available(val versionCode: Int) : PlayUpdateState
    data class Downloading(val versionCode: Int, val progress: Float?) : PlayUpdateState
    data class Ready(val versionCode: Int) : PlayUpdateState
    data class Failed(val versionCode: Int, val message: String) : PlayUpdateState
}

object PlayUpdateCopy {
    const val AVAILABLE = "A new version of Ahaarly is available"
    const val READY = "Update ready"
    const val CANCELLED = "Update cancelled"
    const val FAILED = "Update could not be installed"
    const val CHECK_FAILED = "Could not check for updates"
    const val CHECKING = "Checking for updates\u2026"

    /** UP-13 5: the Version row status in Settings > About. */
    fun status(state: PlayUpdateState, checked: Boolean, checking: Boolean, checkError: String?): String? = when {
        checking -> CHECKING
        checkError != null -> checkError
        state is PlayUpdateState.Available -> "Update available"
        state is PlayUpdateState.Downloading -> "Downloading"
        state is PlayUpdateState.Ready -> "Ready to restart"
        state is PlayUpdateState.Failed -> state.message
        checked -> "Up to date"
        else -> null
    }
}

/** UP-13 6: the thin Play wrapper behind an interface, so tests drive the flow with a fake. */
interface PlayUpdateSource {
    /** Asks Play on the phone; throws when Play cannot be asked. Sends nothing to Ahaarly. */
    suspend fun info(): PlayUpdateInfo
    /** Installs a downloaded flexible update and restarts the app. */
    fun complete()
}

interface PlayUpdatePrefs {
    suspend fun lastCheck(): Instant?
    suspend fun recordCheck(at: Instant)
    suspend fun dismissedVersionCode(): Int?
    suspend fun dismiss(versionCode: Int)
}

/**
 * UP-13: the flexible update flow and the immediate flow for a required update. One update
 * attempt runs at a time. [onEvent] receives the `update_action` telemetry detail.
 */
class PlayUpdateFlow(
    private val source: PlayUpdateSource,
    private val prefs: PlayUpdatePrefs,
    private val clock: () -> Instant = Instant::now,
    private val onEvent: (String) -> Unit = {},
) {
    private val _state = MutableStateFlow<PlayUpdateState>(PlayUpdateState.Idle)
    val state: StateFlow<PlayUpdateState> = _state.asStateFlow()
    private val dismissed = MutableStateFlow<Int?>(null)
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()
    private val _checked = MutableStateFlow(false)
    val checked: StateFlow<Boolean> = _checked.asStateFlow()
    private val _checkError = MutableStateFlow<String?>(null)
    val checkError: StateFlow<String?> = _checkError.asStateFlow()
    private var dismissedLoaded = false
    private var starting = false
    private var pendingType: Int? = null
    private var lastCode: Int? = null

    /** The banner hides an available version I tapped Later on; progress, Ready and failures show. */
    val banner = combine(_state, dismissed) { state, code ->
        if (state is PlayUpdateState.Available && PlayUpdatePolicy.isDismissed(state.versionCode, code)) PlayUpdateState.Idle
        else state
    }

    /** UP-13 2: due check on app start and foreground, and the manual check in Settings. */
    suspend fun check(manual: Boolean) {
        if (_checking.value) return
        loadDismissed()
        val now = clock()
        if (!manual && !PlayUpdatePolicy.isCheckDue(prefs.lastCheck(), now)) {
            refreshDownloaded()
            return
        }
        _checking.value = true
        if (manual) _checkError.value = null
        try {
            val info = source.info()
            prefs.recordCheck(now)
            _checked.value = true
            apply(info)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (manual) _checkError.value = PlayUpdateCopy.CHECK_FAILED
        } finally {
            _checking.value = false
        }
    }

    /** UP-13 3: back in the foreground with a downloaded update, Restart shows again. */
    private suspend fun refreshDownloaded() {
        val info = try { source.info() } catch (e: CancellationException) { throw e } catch (_: Exception) { return }
        if (info.installStatus == PlayInstall.DOWNLOADED) {
            lastCode = info.versionCode
            _state.value = PlayUpdateState.Ready(info.versionCode)
        }
    }

    private fun apply(info: PlayUpdateInfo) {
        lastCode = info.versionCode
        val current = _state.value
        _state.value = when {
            info.installStatus == PlayInstall.DOWNLOADED -> PlayUpdateState.Ready(info.versionCode)
            info.installStatus == PlayInstall.DOWNLOADING || info.installStatus == PlayInstall.PENDING ->
                PlayUpdateState.Downloading(info.versionCode, null)
            PlayUpdatePolicy.route(info, required = false) == PlayUpdateRoute.FLEXIBLE -> when {
                current is PlayUpdateState.Failed && current.versionCode == info.versionCode -> current
                else -> {
                    if (current !is PlayUpdateState.Available || current.versionCode != info.versionCode) onEvent("available")
                    PlayUpdateState.Available(info.versionCode)
                }
            }
            current is PlayUpdateState.Downloading || current is PlayUpdateState.Ready -> current
            else -> PlayUpdateState.Idle
        }
    }

    /**
     * UP-13 3: Update and Try again start Play's flexible flow. [start] opens Play's consent
     * screen for the given update type and returns false when Play would not start it.
     */
    suspend fun update(start: (Int) -> Boolean) {
        val versionCode = when (val s = _state.value) {
            is PlayUpdateState.Available -> s.versionCode
            is PlayUpdateState.Failed -> s.versionCode
            else -> return
        }
        if (starting) return
        starting = true
        try {
            // A Play update answer starts one flow only, so ask again before every attempt.
            val info = source.info()
            if (PlayUpdatePolicy.route(info, required = false) != PlayUpdateRoute.FLEXIBLE) {
                apply(info)
                return
            }
            pendingType = PlayUpdateType.FLEXIBLE
            if (!start(PlayUpdateType.FLEXIBLE)) {
                pendingType = null
                fail(versionCode, PlayUpdateCopy.FAILED)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            pendingType = null
            fail(versionCode, PlayUpdateCopy.FAILED)
        } finally {
            starting = false
        }
    }

    /** The answer from Play's consent screen or full-screen update. */
    fun onFlowResult(result: PlayFlowResult) {
        val type = pendingType
        pendingType = null
        if (type != PlayUpdateType.FLEXIBLE) {
            if (type == PlayUpdateType.IMMEDIATE && result != PlayFlowResult.ACCEPTED)
                onEvent(if (result == PlayFlowResult.CANCELLED) "cancelled" else "failed")
            return
        }
        val versionCode = versionCode() ?: return
        when (result) {
            PlayFlowResult.ACCEPTED -> if (_state.value !is PlayUpdateState.Ready && _state.value !is PlayUpdateState.Downloading)
                _state.value = PlayUpdateState.Downloading(versionCode, null)
            PlayFlowResult.CANCELLED -> fail(versionCode, PlayUpdateCopy.CANCELLED, "cancelled")
            PlayFlowResult.FAILED -> fail(versionCode, PlayUpdateCopy.FAILED)
        }
    }

    /** Play's install state listener: download progress, downloaded, installed or failed. */
    fun onInstallState(status: Int, bytesDownloaded: Long, totalBytes: Long) {
        val versionCode = versionCode() ?: return
        when (status) {
            PlayInstall.PENDING -> _state.value = PlayUpdateState.Downloading(versionCode, null)
            PlayInstall.DOWNLOADING -> _state.value = PlayUpdateState.Downloading(versionCode,
                if (totalBytes > 0) (bytesDownloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else null)
            PlayInstall.DOWNLOADED -> _state.value = PlayUpdateState.Ready(versionCode)
            PlayInstall.INSTALLED -> _state.value = PlayUpdateState.Idle
            PlayInstall.CANCELED -> fail(versionCode, PlayUpdateCopy.CANCELLED, "cancelled")
            PlayInstall.FAILED -> fail(versionCode, PlayUpdateCopy.FAILED)
        }
    }

    /** UP-13 3: Restart installs the downloaded update and reopens Ahaarly. */
    fun restart() {
        if (_state.value !is PlayUpdateState.Ready) return
        onEvent("installed")
        source.complete()
    }

    /** UP-13 3: Later hides the banner for this version code only. */
    suspend fun later() {
        val code = (_state.value as? PlayUpdateState.Available)?.versionCode ?: return
        dismissed.value = code
        prefs.dismiss(code)
    }

    /**
     * UP-13 4: a required update (API `426`) runs Play's immediate flow, or returns
     * [PlayUpdateRoute.LISTING] when Play cannot offer one, so the caller opens the listing.
     */
    suspend fun required(start: (Int) -> Boolean): PlayUpdateRoute {
        val info = try { source.info() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        val route = PlayUpdatePolicy.route(info, required = true)
        if (route != PlayUpdateRoute.IMMEDIATE) return PlayUpdateRoute.LISTING
        pendingType = PlayUpdateType.IMMEDIATE
        return if (start(PlayUpdateType.IMMEDIATE)) PlayUpdateRoute.IMMEDIATE else {
            pendingType = null
            PlayUpdateRoute.LISTING
        }
    }

    private fun fail(versionCode: Int, message: String, detail: String = "failed") {
        onEvent(detail)
        _state.value = PlayUpdateState.Failed(versionCode, message)
    }

    private fun versionCode(): Int? = when (val s = _state.value) {
        PlayUpdateState.Idle -> lastCode
        is PlayUpdateState.Available -> s.versionCode
        is PlayUpdateState.Downloading -> s.versionCode
        is PlayUpdateState.Ready -> s.versionCode
        is PlayUpdateState.Failed -> s.versionCode
    }

    private suspend fun loadDismissed() {
        if (dismissedLoaded) return
        dismissedLoaded = true
        dismissed.compareAndSet(null, prefs.dismissedVersionCode())
    }
}
