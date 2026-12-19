package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** LK-66: which messages may still enter, so a message animates once and never on reopening. */
internal class TurnEntrances(private val openedAt: Long) {
    private val entered = mutableSetOf<String>()

    /** True once, for a message created after its chat was opened. */
    fun claim(id: String, createdAt: Long): Boolean = createdAt >= openedAt && entered.add(id)
}

/**
 * LK-66: my message enters from 12dp below with a fade (200ms, emphasized decelerate) as the
 * composer clears. Drawn in the graphics layer, so the list never recomposes for it (LK-82).
 */
@Composable
internal fun Modifier.turnEnter(entering: Boolean): Modifier {
    val motion = appMotionEnabled()
    val progress = remember { Animatable(if (entering && motion) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) progress.animateTo(1f, AhaarlyMotion.enter(AhaarlyMotion.QUICK))
    }
    val shift = with(LocalDensity.current) { 12.dp.toPx() }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * shift
    }
}

/** LK-67: the length of streamed text that has finished fading in. */
internal fun settledLength(previousTarget: Int, length: Int): Int = previousTarget.coerceAtMost(length)

/**
 * LK-67: a streamed reply fades in chunk by chunk (150ms each), never letter by letter. The
 * earlier chunks stay fully drawn while only the newest one fades.
 */
@Composable
internal fun StreamingReply(text: String, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    val motion = appMotionEnabled()
    var settled by remember { mutableIntStateOf(0) }
    var target by remember { mutableIntStateOf(0) }
    val tail = remember { Animatable(1f) }
    LaunchedEffect(text.length, motion) {
        settled = settledLength(target, text.length)
        target = text.length
        if (!motion || settled >= text.length) { settled = text.length; tail.snapTo(1f); return@LaunchedEffect }
        tail.snapTo(0f)
        tail.animateTo(1f, AhaarlyMotion.inPlace(AhaarlyMotion.SMALL))
        settled = text.length
    }
    val shown = buildAnnotatedString {
        val done = settled.coerceIn(0, text.length)
        append(text.substring(0, done))
        if (done < text.length) withStyle(SpanStyle(color = colors.body.copy(alpha = tail.value))) { append(text.substring(done)) }
    }
    Text(shown, modifier, color = colors.body, style = MaterialTheme.typography.bodyLarge)
}

/** LK-67: the running status line cross-fades into the reply. */
@Composable
internal fun <T> StatusToReply(target: T, content: @Composable (T) -> Unit) {
    val motion = appMotionEnabled()
    Crossfade(target, animationSpec = if (motion) AhaarlyMotion.inPlace(AhaarlyMotion.SMALL) else AhaarlyMotion.instant(),
        label = "Status to reply", content = content)
}
