package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.MealPlanProjection
import java.time.LocalDate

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
