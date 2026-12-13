package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo

// LK-21: keyboard focus is separate from accessibility focus. Material's own
// modal window owns TalkBack traversal, scrim, outside taps and system Back.
// Do not switch input modes, show the IME, or use a timer/animation as a gate.
private fun FocusRequester.tryModalFocus(): Boolean = try {
    requestFocus(FocusDirection.Enter)
} catch (_: IllegalStateException) {
    // The originating lazy row may have been removed while the modal was open.
    false
}

@Composable
internal fun rememberModalEntryFocus(): FocusRequester {
    val requester = remember { FocusRequester() }
    var entered by remember { mutableStateOf(false) }
    val focused = LocalWindowInfo.current.isWindowFocused
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    LaunchedEffect(focused, keyboard) {
        if (focused && keyboard && !entered) {
            withFrameNanos { }
            entered = requester.tryModalFocus()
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
    fun RestoreWhenClosed(active: Boolean) {
        val saved = target
        val focused = LocalWindowInfo.current.isWindowFocused
        val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
        LaunchedEffect(active, focused, keyboard, saved) {
            if (active || !focused || saved == null) return@LaunchedEffect
            // A nested modal/external picker can temporarily own this window.
            // Wait for the surviving parent window, not a fixed duration.
            withFrameNanos { }
            if (target != saved) return@LaunchedEffect
            target = null
            if (keyboard && !saved.opener.tryModalFocus()) saved.fallback?.tryModalFocus()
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
