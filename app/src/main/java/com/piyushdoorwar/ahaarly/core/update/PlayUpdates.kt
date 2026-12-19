package com.piyushdoorwar.ahaarly.core.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * UP-13: Google Play's in-app update answer in plain values, so the policy stays pure Kotlin.
 * The constants repeat the Play In-App Updates library's public values
 * (`UpdateAvailability`, `AppUpdateType`, `ActivityResult`).
 */
data class PlayUpdateInfo(
    val availability: Int,
    val versionCode: Int,
    val immediateAllowed: Boolean,
)

object PlayAvailability {
    const val UNKNOWN = 0
    const val NOT_AVAILABLE = 1
    const val AVAILABLE = 2
    const val IN_PROGRESS = 3
}

object PlayUpdateType {
    const val FLEXIBLE = 0
    const val IMMEDIATE = 1
}

/** What the app does with Play's answer (UP-13 4, UP-14 2, 3). */
enum class PlayUpdateRoute { IMMEDIATE, LISTING, NONE }

/** The result of Play's full-screen update flow (Activity result codes). */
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
    /** UP-14 2: Play reports a version newer than this one, or an update already under way. */
    fun isNewer(info: PlayUpdateInfo?): Boolean = info != null &&
        (info.availability == PlayAvailability.AVAILABLE || info.availability == PlayAvailability.IN_PROGRESS)

    /**
     * UP-14 2, 3 and UP-13 4: any newer version is installed with Play's immediate update, or
     * through the Play listing when Play does not allow it. A server `426` with no answer from
     * Play also opens the listing. With no newer version and no `426`, nothing happens.
     */
    fun route(info: PlayUpdateInfo?, serverRequired: Boolean): PlayUpdateRoute = when {
        isNewer(info) -> if (info!!.immediateAllowed) PlayUpdateRoute.IMMEDIATE else PlayUpdateRoute.LISTING
        serverRequired -> PlayUpdateRoute.LISTING
        else -> PlayUpdateRoute.NONE
    }
}

/** UP-14: either nothing is pending, or a newer version must be installed before use. */
sealed interface PlayUpdateState {
    data object Idle : PlayUpdateState

    /**
     * The Update Ahaarly screen. [message] is the last attempt's outcome, null before any;
     * [autoStart] asks the screen to start Play's update once, for a fresh or resumed update.
     */
    data class Required(
        val versionCode: Int,
        val immediateAllowed: Boolean,
        val message: String? = null,
        val autoStart: Boolean = true,
    ) : PlayUpdateState
}

object PlayUpdateCopy {
    const val TITLE = "Update Ahaarly"
    const val BODY = "A new version of Ahaarly is ready. Update to keep using the app."
    const val CANCELLED = "Update cancelled"
    const val FAILED = "Update could not be installed"
    const val CHECK_FAILED = "Could not check for updates"
    const val CHECKING = "Checking for updates\u2026"

    /** UP-14 5: the Version row status in Settings > About. */
    fun status(state: PlayUpdateState, checked: Boolean, checking: Boolean, checkError: String?): String? = when {
        checking -> CHECKING
        checkError != null -> checkError
        state is PlayUpdateState.Required -> "Update required"
        checked -> "Up to date"
        else -> null
    }
}

/** UP-13 6: the thin Play wrapper behind an interface, so tests drive the flow with a fake. */
interface PlayUpdateSource {
    /** Asks Play on the phone; throws when Play cannot be asked. Sends nothing to Ahaarly. */
    suspend fun info(): PlayUpdateInfo
}

/**
 * UP-14: every newer version from Play is a required update. [onEvent] receives the
 * `update_action` telemetry detail. One update attempt runs at a time.
 */
class PlayUpdateFlow(
    private val source: PlayUpdateSource,
    private val onEvent: (String) -> Unit = {},
) {
    private val _state = MutableStateFlow<PlayUpdateState>(PlayUpdateState.Idle)
    val state: StateFlow<PlayUpdateState> = _state.asStateFlow()
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()
    private val _checked = MutableStateFlow(false)
    val checked: StateFlow<Boolean> = _checked.asStateFlow()
    private val _checkError = MutableStateFlow<String?>(null)
    val checkError: StateFlow<String?> = _checkError.asStateFlow()
    private var starting = false
    private var pending = false

    /** UP-14 1: on every start and foreground, and the manual check in Settings. */
    suspend fun check(manual: Boolean) {
        if (_checking.value || starting) return
        _checking.value = true
        if (manual) _checkError.value = null
        try {
            apply(source.info())
            _checked.value = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // UP-14 4: no answer from Play never blocks; a screen already shown stays.
            if (manual) _checkError.value = PlayUpdateCopy.CHECK_FAILED
        } finally {
            _checking.value = false
        }
    }

    private fun apply(info: PlayUpdateInfo) {
        val current = _state.value
        if (!PlayUpdatePolicy.isNewer(info)) {
            _state.value = PlayUpdateState.Idle
            return
        }
        val resumed = info.availability == PlayAvailability.IN_PROGRESS
        _state.value = if (current is PlayUpdateState.Required && current.versionCode == info.versionCode && !resumed)
            current.copy(immediateAllowed = info.immediateAllowed)
        else {
            if (current !is PlayUpdateState.Required || current.versionCode != info.versionCode) onEvent("available")
            PlayUpdateState.Required(info.versionCode, info.immediateAllowed)
        }
    }

    /**
     * UP-14 3, UP-13 4: the Update action on the Update Ahaarly screen or the server's
     * Update required notice ([serverRequired]). [start] opens Play's full-screen update and
     * returns false when Play would not start it. Returns [PlayUpdateRoute.LISTING] when the
     * caller should open the Play listing instead.
     */
    suspend fun update(serverRequired: Boolean, start: (Int) -> Boolean): PlayUpdateRoute {
        if (starting || pending) return PlayUpdateRoute.NONE
        starting = true
        try {
            // A Play update answer starts one flow only, so ask again before every attempt.
            val info = try { source.info() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            if (info != null) apply(info)
            val required = serverRequired || _state.value is PlayUpdateState.Required
            val route = PlayUpdatePolicy.route(info, required)
            if (route != PlayUpdateRoute.IMMEDIATE) return route
            (_state.value as? PlayUpdateState.Required)?.let { _state.value = it.copy(message = null, autoStart = false) }
            pending = true
            if (!start(PlayUpdateType.IMMEDIATE)) {
                pending = false
                outcome(PlayUpdateCopy.FAILED, "failed")
            }
            return PlayUpdateRoute.IMMEDIATE
        } finally {
            starting = false
        }
    }

    /** The answer from Play's full-screen update. On success Play installs and reopens the app. */
    fun onFlowResult(result: PlayFlowResult) {
        if (!pending) return
        pending = false
        when (result) {
            PlayFlowResult.ACCEPTED -> onEvent("installed")
            PlayFlowResult.CANCELLED -> outcome(PlayUpdateCopy.CANCELLED, "cancelled")
            PlayFlowResult.FAILED -> outcome(PlayUpdateCopy.FAILED, "failed")
        }
    }

    private fun outcome(message: String, detail: String) {
        onEvent(detail)
        (_state.value as? PlayUpdateState.Required)?.let { _state.value = it.copy(message = message, autoStart = false) }
    }
}
