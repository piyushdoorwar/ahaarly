package com.piyushdoorwar.ahaarly.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** LK-80: one small horizontal shake, 3 cycles of 4dp over 300ms, ending where it started. */
internal fun shakeOffset(progress: Float, amplitude: Float = 4f, cycles: Int = 3): Float {
    val t = progress.coerceIn(0f, 1f)
    return amplitude * sin(2f * PI.toFloat() * cycles * t) * (1f - t)
}

/** LK-80: shakes once each time [trigger] changes to a new non-null value; still with motion off. */
internal fun Modifier.shakeOn(trigger: Any?): Modifier = composed {
    val progress = remember { Animatable(1f) }
    val motion = appMotionEnabled()
    val amplitude = with(LocalDensity.current) { 4.dp.toPx() }
    LaunchedEffect(trigger) {
        if (trigger == null || !motion) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, AhaarlyMotion.linear(AhaarlyMotion.SHEET))
    }
    graphicsLayer { translationX = shakeOffset(progress.value, amplitude) }
}

/**
 * LK-63, LK-80: a moment that plays once on this phone (the first voucher redemption, the end of
 * setup). Kept on the device only; it is not part of a backup.
 */
internal class FirstMoments(context: Context) {
    private val store = context.applicationContext.getSharedPreferences("ahaarly_moments", Context.MODE_PRIVATE)

    /** True the first time [moment] is claimed on this install, false after. */
    fun claim(moment: String): Boolean {
        if (store.getBoolean(moment, false)) return false
        store.edit().putBoolean(moment, true).apply()
        return true
    }
}

@Composable
internal fun rememberFirstMoments(): FirstMoments {
    val context = LocalContext.current
    return remember(context) { FirstMoments(context) }
}

/** Where each of the burst's dots ends, as a fraction of the drawing's half width. */
internal fun celebrationDots(count: Int = 12): List<Offset> = List(count) { index ->
    val angle = 2f * PI.toFloat() * index / count
    val reach = if (index % 2 == 0) 1f else 0.7f
    Offset(cos(angle) * reach, sin(angle) * reach)
}

/**
 * LK-80, LK-82: the one small celebration, drawn in theme colours with no file or library: twelve
 * dots move out from the centre and fade (600ms), once, never looped, and never with motion off.
 * It sits over other content and takes no input.
 */
@Composable
internal fun Celebration(play: Boolean, modifier: Modifier = Modifier, reach: androidx.compose.ui.unit.Dp = 48.dp) {
    val colors = LocalAhaarlyColors.current
    val motion = appMotionEnabled()
    val progress = remember { Animatable(0f) }
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(play, motion) {
        if (!play || !motion) return@LaunchedEffect
        try {
            progress.snapTo(0f)
            progress.animateTo(1f, AhaarlyMotion.enter(AhaarlyMotion.CREDITS))
        } finally {
            done = true
        }
    }
    // The frames are read in the layer and draw phases only, so they skip composition (LK-82).
    if (!play || !motion || done) return
    val dots = remember { celebrationDots() }
    val tones = listOf(colors.accent, colors.warning, colors.primary)
    Canvas(modifier.graphicsLayer { alpha = 1f - progress.value }) {
        // The dots may travel past the drawing's own bounds; nothing here clips them.
        val distance = reach.toPx()
        val radius = 3.dp.toPx()
        dots.forEachIndexed { index, end ->
            drawCircle(tones[index % tones.size], radius,
                center + Offset(end.x * distance * progress.value, end.y * distance * progress.value))
        }
    }
}
