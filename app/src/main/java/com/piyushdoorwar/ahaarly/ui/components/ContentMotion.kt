package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import kotlin.math.roundToInt

/** LK-68, LK-72: the delay before row [index] fades in; rows past the limit appear with the last. */
internal fun staggerDelay(index: Int, step: Int, limit: Int): Int = index.coerceIn(0, limit - 1) * step

/**
 * LK-68: content that grows open from its top edge (250ms, emphasized decelerate) and fades in.
 * Only its measured height and alpha change, so the list below moves with it and nothing
 * recomposes per frame.
 */
@Composable
internal fun Modifier.growOpen(entering: Boolean, millis: Int = AhaarlyMotion.CARD): Modifier {
    val motion = appMotionEnabled()
    val progress = remember { Animatable(if (entering && motion) 0f else 1f) }
    LaunchedEffect(Unit) { if (progress.value < 1f) progress.animateTo(1f, AhaarlyMotion.enter(millis)) }
    return this.clipToBounds().layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val height = (placeable.height * progress.value).roundToInt()
        layout(placeable.width, height) { placeable.place(0, 0) }
    }.graphicsLayer { alpha = progress.value }
}

/** LK-68, LK-72: a row that fades in after the rows before it, 30ms (or 20ms) apart. */
@Composable
internal fun Modifier.staggerIn(entering: Boolean, index: Int, step: Int, limit: Int): Modifier {
    val motion = appMotionEnabled()
    val alpha = remember { Animatable(if (entering && motion) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (alpha.value < 1f) alpha.animateTo(1f, AhaarlyMotion.enter(AhaarlyMotion.QUICK, staggerDelay(index, step, limit)))
    }
    return graphicsLayer { this.alpha = alpha.value }
}

/**
 * LK-68, LK-81: a figure that counts from its old value to its new one (400ms, standard). An
 * unchanged value does not move, and with animations removed the new value shows at once.
 */
@Composable
internal fun countUp(value: Double, millis: Int = AhaarlyMotion.PAGE): Double {
    val motion = appMotionEnabled()
    val shown = androidx.compose.animation.core.animateFloatAsState(
        value.toFloat(), if (motion) AhaarlyMotion.inPlace(millis) else AhaarlyMotion.instant(), label = "Count up",
    )
    return if (motion) shown.value.toDouble() else value
}

/**
 * LK-69: a Food log or My Foods row that is added expands into place and fades in (250ms); a
 * removed row fades and collapses (200ms); the other rows move with it, so the list never jumps.
 */
@Composable
internal fun androidx.compose.foundation.lazy.LazyItemScope.listRowMotion(): Modifier =
    if (appMotionEnabled()) Modifier.animateItem(
        fadeInSpec = AhaarlyMotion.enter(AhaarlyMotion.CARD),
        placementSpec = AhaarlyMotion.spatial<androidx.compose.ui.unit.IntOffset>(),
        fadeOutSpec = AhaarlyMotion.exit(AhaarlyMotion.QUICK),
    ) else Modifier
