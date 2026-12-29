package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** LK-82, LK-110: an in-place change of [millis], or none with system animations removed. */
@Composable
internal fun <T> inPlaceMotion(millis: Int): FiniteAnimationSpec<T> =
    if (appMotionEnabled()) AhaarlyMotion.inPlace(millis) else AhaarlyMotion.instant()

/** LK-103: content that follows a placeholder fades in once; a refresh of shown content never sets [loading]. */
@Composable
internal fun Modifier.settlesIn(loading: Boolean): Modifier {
    val alpha by animateFloatAsState(if (loading) 0f else 1f,
        if (loading) AhaarlyMotion.instant() else inPlaceMotion(AhaarlyMotion.SMALL), label = "Content settles")
    return graphicsLayer { this.alpha = alpha }
}

/** LK-106: a reason or an error opens in place and what is below moves with it. Null closes it again. */
@Composable
internal fun ReasonLine(
    text: String?, modifier: Modifier = Modifier, color: Color = LocalAhaarlyColors.current.muted,
    style: TextStyle = MaterialTheme.typography.bodySmall,
) {
    var last by remember { mutableStateOf(text) }
    if (text != null) last = text
    val motion = appMotionEnabled()
    AnimatedVisibility(text != null, modifier,
        enter = if (motion) expandVertically(AhaarlyMotion.inPlace<IntSize>(AhaarlyMotion.SMALL)) + fadeIn(AhaarlyMotion.inPlace(AhaarlyMotion.SMALL))
            else EnterTransition.None,
        exit = if (motion) shrinkVertically(AhaarlyMotion.inPlace<IntSize>(AhaarlyMotion.SMALL)) + fadeOut(AhaarlyMotion.inPlace(AhaarlyMotion.SMALL))
            else ExitTransition.None) {
        Text(last.orEmpty(), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = color, style = style)
    }
}

/** LK-108: a figure whose words change cross-fades in its place. */
@Composable
internal fun <T> SwapInPlace(value: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    Crossfade(value, modifier, animationSpec = inPlaceMotion(AhaarlyMotion.SMALL), label = "Swap") { content(it) }
}

/** LK-109: the reported level as 0..1. Android gives no range; phones report about -2 to 10 dB. */
internal fun listeningLevel(rmsDb: Float): Float = if (rmsDb.isNaN()) 0f else ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)

/** LK-109: the height of bar [index] of three, so the middle one moves most and none disappears. */
internal fun listeningBar(level: Float, index: Int): Float = 0.25f + 0.75f * level * (if (index == 1) 1f else 0.6f)

/** LK-109: three bars that follow the microphone, or a still microphone with animations removed. The word stands beside it. */
@Composable
internal fun ListeningMark(level: () -> Float, modifier: Modifier = Modifier) {
    val color = LocalAhaarlyColors.current.accent
    if (!appMotionEnabled()) {
        Icon(painterResource(AppIcons.voice), null, modifier.size(16.dp), tint = color)
        return
    }
    Row(modifier.height(16.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            val height by animateFloatAsState(listeningBar(level(), index), AhaarlyMotion.inPlace(AhaarlyMotion.PRESS), label = "Listening")
            Box(Modifier.width(3.dp).height(16.dp).graphicsLayer { scaleY = height }.background(color, CircleShape))
        }
    }
}
