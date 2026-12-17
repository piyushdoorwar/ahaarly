package com.piyushdoorwar.ahaarly.ui.day

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MealPlanSuggestionTest {
    private val today = LocalDate.parse("2026-12-11")
    private fun suggestion(selected: LocalDate? = today, enabled: Boolean = true, dismissed: String? = null,
        planExists: Boolean = false) = mealPlanSuggestionText(today, selected, enabled, dismissed, planExists)

    @Test fun MP_40_MP_67_the_chip_opens_the_meal_plan_tab_with_one_label() {
        assertEquals("Plan today's meals", suggestion())
    }

    @Test fun MP_41_MP_42_dismissal_is_food_day_scoped_and_switch_only_hides_suggestion() {
        assertNull(suggestion(dismissed = today.toString()))
        assertEquals("Plan today's meals", suggestion(dismissed = today.minusDays(1).toString()))
        assertNull(suggestion(enabled = false))
        assertNull(suggestion(selected = today.minusDays(1)))
        assertNull(suggestion(selected = today.plusDays(1)))
        assertNull(suggestion(selected = null))
    }

    @Test fun MP_38_MP_67_hide_once_the_fixed_plan_has_a_meal() {
        assertNull(suggestion(planExists = true))
    }
}
