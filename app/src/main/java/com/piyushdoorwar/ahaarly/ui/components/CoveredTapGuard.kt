package com.piyushdoorwar.ahaarly.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.SearchEvent
import android.view.View
import android.view.Window
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.DialogWindowProvider
import com.piyushdoorwar.ahaarly.core.privacy.CoveredTaps
import com.piyushdoorwar.ahaarly.core.privacy.TouchVerdict
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/**
 * SEC-16: while this is on screen, its window (the app's, or the dialog's own) drops every tap that
 * Android marks as passed through another app's window. TalkBack, Switch Access and other accessibility
 * tools don't set that mark, so they keep working. True after a dropped tap, until one arrives uncovered.
 */
@Composable
internal fun rememberCoveredTapGuard(): Boolean {
    val view = LocalView.current
    var covered by remember(view) { mutableStateOf(false) }
    DisposableEffect(view) {
        val window = view.hostWindow()
        val original = window?.callback
        if (window == null || original == null) return@DisposableEffect onDispose { }
        val guard = CoveredTapCallback(original) { covered = it }
        window.callback = guard
        onDispose {
            guard.active = false
            if (window.callback === guard) window.callback = original
        }
    }
    return covered
}

@Composable
internal fun CoveredTapText(covered: Boolean) {
    if (covered) Text(CoveredTaps.MESSAGE, color = LocalAhaarlyColors.current.warning, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

/** The guard and its line together, for a dialog or a page whose content is always composed. */
@Composable
internal fun CoveredTapNotice() = CoveredTapText(rememberCoveredTapGuard())

private fun View.hostWindow(): Window? =
    generateSequence(parent) { it.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
        ?: (this as? DialogWindowProvider)?.window ?: context.activity()?.window

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** Kotlin's delegation leaves out Java default methods, so those are passed on by hand. */
internal class CoveredTapCallback(private val original: Window.Callback, private val onTap: (covered: Boolean) -> Unit) :
    Window.Callback by original {
    var active = true
    private val taps = CoveredTaps()

    override fun dispatchTouchEvent(event: MotionEvent?): Boolean {
        if (event == null || !active) return original.dispatchTouchEvent(event)
        val starts = event.actionMasked == MotionEvent.ACTION_DOWN
        val covered = event.flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED != 0
        val verdict = taps.verdict(starts, covered)
        if (starts || verdict == TouchVerdict.CANCEL) onTap(covered)
        return when (verdict) {
            TouchVerdict.PASS -> original.dispatchTouchEvent(event)
            TouchVerdict.DROP -> true
            TouchVerdict.CANCEL -> {
                val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                try { original.dispatchTouchEvent(cancel) } finally { cancel.recycle() }
            }
        }
    }

    override fun onSearchRequested(event: SearchEvent?): Boolean = original.onSearchRequested(event)
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) =
        original.onProvideKeyboardShortcuts(data, menu, deviceId)
    override fun onPointerCaptureChanged(hasCapture: Boolean) = original.onPointerCaptureChanged(hasCapture)
}
