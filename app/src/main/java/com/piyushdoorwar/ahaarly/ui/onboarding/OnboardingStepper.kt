package com.piyushdoorwar.ahaarly.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.onboarding.OnboardingStep
import com.piyushdoorwar.ahaarly.core.onboarding.StepState
import com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/**
 * ON-03: six numbered marks joined by lines. A tick for a finished step, a dash for a skipped one, the current
 * step highlighted. There is no "Step N of 6" text on screen; [announcement] is for TalkBack only.
 */
@Composable
internal fun OnboardingStepper(states: List<Pair<OnboardingStep, StepState>>, announcement: String, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    Row(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = announcement },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        states.forEachIndexed { index, (step, state) ->
            StepMark(step.number, state)
            if (index != states.lastIndex) {
                val joined = state == StepState.DONE || state == StepState.SKIPPED
                Box(
                    Modifier.weight(1f).height(2.dp)
                        .background(if (joined) colors.accent else colors.border),
                )
            }
        }
    }
}

private fun Modifier.padding4(): Modifier = this.then(Modifier.padding(horizontal = 4.dp))

@Composable
private fun StepMark(number: Int, state: StepState) {
    val colors = LocalAhaarlyColors.current
    val container: Color
    val content: Color
    val border: Color
    when (state) {
        StepState.DONE -> { container = colors.accent; content = colors.onAccent; border = colors.accent }
        StepState.SKIPPED -> { container = colors.surfaceRaised; content = colors.muted; border = colors.borderStrong }
        StepState.CURRENT -> { container = colors.primaryTint; content = colors.accent; border = colors.accent }
        StepState.PENDING -> { container = colors.background; content = colors.muted; border = colors.border }
    }
    // ON-03: the tick draws in over 200 ms and is static when motion is off.
    val motion = appMotionEnabled()
    val scale = remember { Animatable(1f) }
    LaunchedEffect(state, motion) {
        if (state == StepState.DONE && motion) {
            scale.snapTo(0.4f)
            scale.animateTo(1f, com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.enter(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.QUICK))
        } else scale.snapTo(1f)
    }
    Surface(
        modifier = Modifier.size(28.dp).clearAndSetSemantics { },
        shape = CircleShape, color = container, contentColor = content, border = BorderStroke(2.dp, border),
    ) {
        Box(Modifier.scale(scale.value), contentAlignment = Alignment.Center) {
            when (state) {
                StepState.DONE -> Image(painterResource(AppIcons.check), null, Modifier.size(16.dp), colorFilter = ColorFilter.tint(content))
                StepState.SKIPPED -> Box(Modifier.size(width = 10.dp, height = 2.dp).background(content))
                else -> Text(number.toString(), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
