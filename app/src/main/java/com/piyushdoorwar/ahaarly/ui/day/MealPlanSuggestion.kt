package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.MaterialTheme
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.data.db.MealPlanProjection
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import java.time.LocalDate
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel

internal fun mealPlanSuggestionText(today: LocalDate, selected: LocalDate?, enabled: Boolean,
    dismissed: String?, projection: MealPlanProjection, hasLogged: Boolean): String? {
    val day = today.toString()
    if (!enabled || selected != today || dismissed == day || projection.active(day) != null ||
        projection.planningStarted(day)) return null
    return if (hasLogged) "Plan the rest of today" else "Plan today's meals"
}

internal data class PlanSuggestionFeedback(val label: String, val enabled: Boolean, val detail: String?)

internal fun planSuggestionFeedback(text: String, busy: Boolean, generating: Boolean, error: String?): PlanSuggestionFeedback =
    when {
        generating -> PlanSuggestionFeedback("Generating meal plan…", false, "Nothing is logged while planning.")
        busy -> PlanSuggestionFeedback(text, false, "Wait for the current chat action to finish.")
        error != null -> PlanSuggestionFeedback("Retry plan generation", true, error)
        else -> PlanSuggestionFeedback(text, true, null)
    }

@Composable
internal fun MealPlanSuggestion(text: String, onSend: () -> Unit, onDismiss: () -> Unit,
    busy: Boolean = false, generating: Boolean = false, error: String? = null) {
    val feedback = planSuggestionFeedback(text, busy, generating, error)
    Column(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AssistChip(onClick = onSend, enabled = feedback.enabled, label = { ChipLabel(feedback.label) })
            IconButton(onClick = onDismiss, enabled = !busy) { Icon(painterResource(AppIcons.close), contentDescription = "Dismiss meal plan suggestion") }
        }
        feedback.detail?.let {
            Text(it, style = MaterialTheme.typography.bodySmall,
                color = if (error != null && !busy) LocalAhaarlyColors.current.warning else LocalAhaarlyColors.current.muted,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}
