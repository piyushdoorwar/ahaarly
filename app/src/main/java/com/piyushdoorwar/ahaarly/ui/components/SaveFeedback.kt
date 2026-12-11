package com.piyushdoorwar.ahaarly.ui.components

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlin.math.abs

/** LK-14: ephemeral, single-use feedback for an actual local save, never a historical receipt. */
internal class SaveFeedbackEvent(private val createdAt: Long) {
    private var played = false

    fun claim(now: Long): Boolean {
        if (played || now - createdAt !in 0L..2_000L) return false
        played = true
        return true
    }
}

internal const val SAVE_FEEDBACK_MILLIS = 200

/** Exactly one pulse, with no layout size changes. */
internal fun savePulse(progress: Float): Float =
    1f + 0.03f * (1f - abs(2f * progress.coerceIn(0f, 1f) - 1f))

@Composable
internal fun SaveFeedback(event: SaveFeedbackEvent?, content: @Composable (Float, Modifier) -> Unit) {
    val view = LocalView.current
    val progress = remember(event) { Animatable(1f) }
    val motion = appMotionEnabled()
    LaunchedEffect(event, motion) {
        // Settle a pulse when a modal opens; never replay a consumed save event.
        progress.snapTo(1f)
        if (event?.claim(SystemClock.elapsedRealtime()) != true) return@LaunchedEffect
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        if (!motion) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(SAVE_FEEDBACK_MILLIS, easing = LinearEasing))
    }
    val displayed = if (motion) progress.value else 1f
    content(displayed, Modifier.graphicsLayer {
        val scale = savePulse(displayed)
        scaleX = scale
        scaleY = scale
    })
}

/** The tick is drawn as two connected strokes over the same 200 ms as the pulse. */
@Composable
internal fun SaveTick(progress: Float, tint: Color) {
    Canvas(Modifier.size(16.dp)) {
        val start = Offset(size.width * .16f, size.height * .51f)
        val middle = Offset(size.width * .41f, size.height * .76f)
        val end = Offset(size.width * .86f, size.height * .24f)
        val first = (progress / .36f).coerceIn(0f, 1f)
        val second = ((progress - .36f) / .64f).coerceIn(0f, 1f)
        val width = 2.dp.toPx()
        if (first > 0f) drawLine(tint, start, start + (middle - start) * first, width, StrokeCap.Round)
        if (second > 0f) drawLine(tint, middle, middle + (end - middle) * second, width, StrokeCap.Round)
    }
}

@Composable
internal fun SaveConfirmationRow(text: String, event: SaveFeedbackEvent?, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    SaveFeedback(event) { progress, motion ->
        Row(modifier.then(motion).semantics { if (event != null) liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SaveTick(progress, colors.accent)
            Text(text, color = colors.ink, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
