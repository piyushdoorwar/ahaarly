package com.piyushdoorwar.ahaarly.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.dp

internal const val ICON_MOTION_MILLIS = com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SMALL
internal const val ICON_TRANSITION_SCALE = 0.8f

internal enum class IconMotion { NONE, FADE, FADE_SCALE_BLUR }

internal fun iconMotion(animationsEnabled: Boolean, sdk: Int): IconMotion = when {
    !animationsEnabled -> IconMotion.NONE
    sdk >= 31 -> IconMotion.FADE_SCALE_BLUR
    else -> IconMotion.FADE
}

/** LK-16: the caller owns the fixed-size slot and its current accessible action. */
@Composable
internal fun <T> StateIcon(
    state: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit,
) {
    val motion = iconMotion(appMotionEnabled(), Build.VERSION.SDK_INT)
    if (motion == IconMotion.NONE) {
        Box(modifier, contentAlignment = Alignment.Center) { content(state) }
        return
    }
    AnimatedContent(
        targetState = state,
        modifier = modifier,
        contentAlignment = Alignment.Center,
        transitionSpec = {
            val enter = fadeIn(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.enter(ICON_MOTION_MILLIS))
            val exit = fadeOut(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.exit(ICON_MOTION_MILLIS))
            if (motion == IconMotion.FADE_SCALE_BLUR) {
                ((enter + scaleIn(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.enter(ICON_MOTION_MILLIS), initialScale = ICON_TRANSITION_SCALE)) togetherWith
                    (exit + scaleOut(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.exit(ICON_MOTION_MILLIS), targetScale = ICON_TRANSITION_SCALE))).using(null)
            } else (enter togetherWith exit).using(null)
        },
        label = "State icon",
    ) { icon ->
        val blur = if (motion == IconMotion.FADE_SCALE_BLUR) {
            val radius by transition.animateFloat(
                transitionSpec = { com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(ICON_MOTION_MILLIS) }, label = "Icon blur",
            ) { phase -> if (phase == EnterExitState.Visible) 0f else 1.5f }
            if (radius > 0f) Modifier.blur(radius.dp) else Modifier
        } else Modifier
        Box(blur, contentAlignment = Alignment.Center) { content(icon) }
    }
}
