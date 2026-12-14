package com.piyushdoorwar.ahaarly.ui.components

import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView

// LK-21: keyboard focus is separate from accessibility focus. Material's own
// modal window owns TalkBack traversal, scrim, outside taps and system Back.
// Do not switch input modes, show the IME, or use a timer/animation as a gate.
private fun FocusRequester.tryModalFocus(): Boolean = try {
    requestFocus(FocusDirection.Enter)
} catch (_: IllegalStateException) {
    // The originating lazy row may have been removed while the modal was open.
    false
}

private data class ModalWindowState(val focused: Boolean, val keyboard: Boolean)

/** Observe the actual Android window containing this Compose root, including a new dialog window.
 *  Composition locals can be inherited across a modal transition before the new root has focus.
 *  Never request a change of input mode: touch users retain native touch behaviour.
 */
@Composable
private fun rememberModalWindowState(): ModalWindowState {
    val view = LocalView.current
    fun current() = ModalWindowState(view.hasWindowFocus(), !view.isInTouchMode)
    var state by remember(view) { mutableStateOf(current()) }
    DisposableEffect(view) {
        val observer = view.viewTreeObserver
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { state = current() }
        val touch = ViewTreeObserver.OnTouchModeChangeListener { state = current() }
        observer.addOnWindowFocusChangeListener(focus)
        observer.addOnTouchModeChangeListener(touch)
        state = current()
        onDispose {
            val live = if (observer.isAlive) observer else view.viewTreeObserver
            if (live.isAlive) {
                live.removeOnWindowFocusChangeListener(focus)
                live.removeOnTouchModeChangeListener(touch)
            }
        }
    }
    return state
}

/** Try after placement; retry only a rejected request, never wait for an animation or wall-clock timer. */
private suspend fun FocusRequester.requestWhenPlaced(): Boolean {
    repeat(4) {
        withFrameNanos { }
        if (tryModalFocus()) return true
    }
    return false
}

@Composable
internal fun rememberModalEntryFocus(): FocusRequester {
    val requester = remember { FocusRequester() }
    var entered by remember { mutableStateOf(false) }
    val window = rememberModalWindowState()
    LaunchedEffect(window) {
        if (window.focused && window.keyboard && !entered) {
            entered = requester.requestWhenPlaced()
        }
    }
    return requester
}

internal class ModalFocusOwner {
    private data class ReturnTarget(val opener: FocusRequester, val fallback: FocusRequester?)
    private var target by mutableStateOf<ReturnTarget?>(null)

    fun capture(opener: FocusRequester, fallback: FocusRequester? = null) {
        target = ReturnTarget(opener, fallback)
    }

    @Composable
    fun RestoreWhenClosed(active: Boolean, preferFallback: Boolean = false) {
        val saved = target
        val window = rememberModalWindowState()
        LaunchedEffect(active, window, saved, preferFallback) {
            if (active || !window.focused || saved == null) return@LaunchedEffect
            // A nested modal/external picker can temporarily own this window.
            // Wait for the surviving parent window, not a fixed duration.
            if (window.keyboard) {
                // A successful deletion can invalidate its opener before the
                // database's observable list has caught up with the receipt.
                if (preferFallback && saved.fallback != null) {
                    saved.fallback.requestWhenPlaced()
                } else if (!saved.opener.requestWhenPlaced() && target == saved) {
                    saved.fallback?.requestWhenPlaced()
                }
            }
            if (target == saved) target = null
        }
    }
}

@Composable
internal fun rememberModalFocusOwner(): ModalFocusOwner = remember { ModalFocusOwner() }

/** Escape follows the exact same guarded cancellation path as Close. */
internal fun Modifier.modalEscape(onDismiss: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    if (event.key != Key.Escape) false
    else {
        if (event.type == KeyEventType.KeyUp) onDismiss()
        true
    }
}
