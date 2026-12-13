package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.PlanMealState
import org.junit.Assert.assertEquals
import org.junit.Test

class MealPlanActionFeedbackTest {
    private fun feedback(state: PlanMealState = PlanMealState.AVAILABLE, active: Boolean = true,
        today: Boolean = true, busy: Boolean = false, targeted: Boolean = false) =
        mealPlanActionFeedback(state, active, today, busy, targeted)

    @Test fun MP_26_LK_24_LK_26_targeted_pending_is_not_a_logged_receipt() {
        assertEquals(MealPlanActionFeedback.AVAILABLE, feedback())
        assertEquals(MealPlanActionFeedback.PREPARING, feedback(busy = true, targeted = true))
        assertEquals(MealPlanActionFeedback.PREPARING, feedback(PlanMealState.PENDING, busy = true, targeted = true))
        assertEquals(MealPlanActionFeedback.PENDING, feedback(PlanMealState.PENDING))
        assertEquals(MealPlanActionFeedback.LOGGED, feedback(PlanMealState.LOGGED, busy = true, targeted = true))
    }

    @Test fun LK_27_other_actions_are_blocked_and_stale_or_future_plans_cannot_start() {
        assertEquals(MealPlanActionFeedback.BLOCKED, feedback(busy = true))
        assertEquals(MealPlanActionFeedback.HIDDEN, feedback(active = false))
        assertEquals(MealPlanActionFeedback.HIDDEN, feedback(today = false))
        assertEquals(MealPlanActionFeedback.AVAILABLE, feedback(busy = false, targeted = true))
    }
}
