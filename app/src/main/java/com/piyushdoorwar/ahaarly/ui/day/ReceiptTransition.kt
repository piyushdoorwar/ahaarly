package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry

internal const val RECEIPT_MOTION_MILLIS = com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.QUICK

internal fun receiptMotionDuration(animationsEnabled: Boolean): Int =
    if (animationsEnabled) RECEIPT_MOTION_MILLIS else 0

/** Keep the outgoing proposal's rows alive until its fade completes, even after Room changes them. */
internal data class ReceiptPresentation(
    val foods: List<FoodEntry>, val drinks: List<DrinkEntry>,
    val hasLogged: Boolean, val hasActions: Boolean,
) {
    val hasProposal: Boolean get() = foods.isNotEmpty() || drinks.isNotEmpty()
    val hasReceipt: Boolean get() = hasLogged || hasActions
    val hasContent: Boolean get() = hasProposal || hasReceipt
}

/** Animate a real save, not a draft edit, a discard, an action-only receipt or a sync update. */
internal fun animateReceiptChange(
    hadProposal: Boolean, hasProposal: Boolean, hasLogged: Boolean,
    animationsEnabled: Boolean,
): Boolean = animationsEnabled && hadProposal && !hasProposal && hasLogged

/** LK-15: one keyed layout slot owns both versions of the card. */
@Composable
internal fun ReceiptTransition(
    presentation: ReceiptPresentation,
    content: @Composable (ReceiptPresentation, Boolean) -> Unit,
) {
    val animationsEnabled = appMotionEnabled()
    if (!animationsEnabled) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth()) { content(presentation, true) }
        return
    }
    AnimatedContent(
        targetState = presentation,
        contentKey = { it.hasProposal },
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopStart,
        transitionSpec = {
            if (animateReceiptChange(initialState.hasProposal, targetState.hasProposal, targetState.hasLogged, animationsEnabled)) {
                val duration = receiptMotionDuration(animationsEnabled)
                (fadeIn(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.enter(duration)) togetherWith fadeOut(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.exit(duration)))
                    .using(SizeTransform(clip = true) { _, _ -> com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(duration) })
            } else {
                (EnterTransition.None togetherWith ExitTransition.None).using(null)
            }
        },
        label = "Proposal to receipt",
    ) { state ->
        // The outgoing card remains visible, but no longer offers actionable controls.
        content(state, state.hasProposal == presentation.hasProposal)
    }
}
