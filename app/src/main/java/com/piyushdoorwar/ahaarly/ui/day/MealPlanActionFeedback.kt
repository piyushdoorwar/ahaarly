package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.PlanMealState

/** MP-26 / LK-24/26/27: only persisted projection state can claim a meal is logged. */
internal enum class MealPlanActionFeedback(val label: String) {
    AVAILABLE("Log this"), BLOCKED("Log this"), PREPARING("Preparing review…"),
    PENDING("Review pending"), LOGGED("Logged"), HIDDEN("")
}

internal fun mealPlanActionFeedback(state: PlanMealState, active: Boolean, today: Boolean,
    busy: Boolean, targeted: Boolean): MealPlanActionFeedback = when {
    state == PlanMealState.LOGGED -> MealPlanActionFeedback.LOGGED
    busy && targeted -> MealPlanActionFeedback.PREPARING
    state == PlanMealState.PENDING -> MealPlanActionFeedback.PENDING
    !active || !today -> MealPlanActionFeedback.HIDDEN
    busy -> MealPlanActionFeedback.BLOCKED
    else -> MealPlanActionFeedback.AVAILABLE
}
