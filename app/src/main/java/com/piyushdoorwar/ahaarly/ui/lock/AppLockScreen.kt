package com.piyushdoorwar.ahaarly.ui.lock

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.inspector.WindowInspector
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.components.AppMark
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** SEC-13: all there is until the app is unlocked. The app itself is not composed under it. */
@Composable
internal fun AppLockScreen(onShown: () -> Unit, onUnlock: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    LaunchedEffect(Unit) {
        // The frame that drew the app, its sheets and its dialogs is gone by the second one.
        withFrameNanos { }
        withFrameNanos { }
        onShown()
    }
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(AhaarlySpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.l, Alignment.CenterVertically)) {
        AppMark(72.dp, filled = true)
        Text("Ahaarly is locked", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = colors.ink)
        PrimaryButton(onClick = onUnlock) { Text("Unlock") }
    }
}

/**
 * SEC-13: while the app is in the background its windows are blank, so coming back to a locked app never
 * shows a frame of what was there. Other windows (sheets, dialogs, menus) are found by their activity.
 */
internal class BlankWhileAway(private val activity: Activity) {
    private var hidden = emptyList<View>()

    fun hide() {
        val content = activity.findViewById<View>(android.R.id.content)
        val own = WindowInspector.getGlobalWindowViews().filter { it !== activity.window.decorView && it.context.activity() === activity }
        hidden = (own + listOfNotNull(content)).onEach { it.alpha = 0f }
    }

    fun show() {
        hidden.forEach { it.alpha = 1f }
        hidden = emptyList()
    }

    private tailrec fun Context?.activity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.activity()
        else -> null
    }
}
