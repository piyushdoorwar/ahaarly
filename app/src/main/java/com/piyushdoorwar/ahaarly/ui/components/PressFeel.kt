package com.piyushdoorwar.ahaarly.ui.components

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion

/** LK-64: the scale a control is drawn at, 0.97 while held and 1 otherwise. */
internal fun pressedScale(pressed: Boolean, enabled: Boolean, motion: Boolean, held: Float = AhaarlyMotion.PRESSED_SCALE): Float =
    if (pressed && enabled && motion) held else 1f

/**
 * LK-64: buttons, tappable cards and rows scale to 0.97 while held (100ms) and settle back with
 * the spatial spring, without overshoot, beside the ripple. The scale is read in the draw layer,
 * so pressing never recomposes the content (LK-82). With animations removed nothing moves.
 */
@Composable
internal fun Modifier.pressFeel(
    interaction: InteractionSource, enabled: Boolean = true, held: Float = AhaarlyMotion.PRESSED_SCALE,
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val target = pressedScale(pressed, enabled, appMotionEnabled(), held)
    val scale by animateFloatAsState(
        target,
        if (target < 1f) AhaarlyMotion.inPlace(AhaarlyMotion.PRESS) else AhaarlyMotion.spatial(),
        label = "Pressed scale",
    )
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * LK-65: platform haptics only. CONFIRM after a real commit (LK-63's moments and Save, Redeem and
 * Back up now), REJECT on a refused input; nothing on scrolling, typing, tabs or toggles.
 */
internal class CommitHaptics(private val view: View) {
    fun confirm() { view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
    fun reject() { view.performHapticFeedback(HapticFeedbackConstants.REJECT) }
}

@Composable
internal fun rememberCommitHaptics(): CommitHaptics {
    val view = LocalView.current
    return remember(view) { CommitHaptics(view) }
}
