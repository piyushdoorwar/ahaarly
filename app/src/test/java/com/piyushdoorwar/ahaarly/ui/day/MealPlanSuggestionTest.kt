package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.chat.MealPlan
import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.chat.weekDigest
import com.piyushdoorwar.ahaarly.data.db.MealPlanProjection
import com.piyushdoorwar.ahaarly.data.db.planNudgeAction
import com.piyushdoorwar.ahaarly.data.db.storedPlanAction
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class MealPlanSuggestionTest {
    private val today = LocalDate.parse("2026-12-11")
    private fun suggestion(selected: LocalDate? = today, enabled: Boolean = true, dismissed: String? = null,
        projection: MealPlanProjection = MealPlanProjection(), logged: Boolean = false) =
        mealPlanSuggestionText(today, selected, enabled, dismissed, projection, logged)

    @Test fun MP_40_first_log_changes_suggestion() {
        assertEquals("Plan today's meals", suggestion())
        assertEquals("Plan the rest of today", suggestion(logged = true))
    }

    @Test fun MP_41_MP_42_dismissal_is_food_day_scoped_and_switch_only_hides_suggestion() {
        assertNull(suggestion(dismissed = today.toString()))
        assertEquals("Plan today's meals", suggestion(dismissed = today.minusDays(1).toString()))
        assertNull(suggestion(enabled = false))
        assertNull(suggestion(selected = today.minusDays(1)))
        assertNull(suggestion(selected = today.plusDays(1)))
        assertNull(suggestion(selected = null))
    }

    @Test fun MP_38_MP_40_hide_for_active_plan_or_planning_started_today() {
        val targets = DailyTargets()
        val digest = weekDigest(today, emptyList(), { targets }, false)
        fun plan(date: LocalDate) = storedPlanAction("p", "chat", 1L,
            MealPlan(date.toString(), "full_day", emptyList(), ""), targets, digest)
        assertNull(suggestion(projection = MealPlanProjection(listOf(plan(today)))))
        assertEquals("Plan today's meals", suggestion(projection = MealPlanProjection(listOf(plan(today.plusDays(1))))))
        assertNull(suggestion(projection = MealPlanProjection(listOf(planNudgeAction("user", today.toString(), false)))))
        assertEquals("Plan today's meals", suggestion(projection = MealPlanProjection(listOf(
            planNudgeAction("user", today.minusDays(1).toString(), true)))))
    }
}
