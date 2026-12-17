package com.piyushdoorwar.ahaarly.ui.day

import java.time.LocalDate

/** MP-40/41/67: the chip opens the Meal plan tab; it hides once the fixed plan has any meal. */
internal fun mealPlanSuggestionText(today: LocalDate, selected: LocalDate?, enabled: Boolean,
    dismissed: String?, planExists: Boolean): String? {
    if (!enabled || selected != today || dismissed == today.toString() || planExists) return null
    return "Plan today's meals"
}
