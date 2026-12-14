package com.piyushdoorwar.ahaarly.ui.day

internal enum class FoodReviewOperation { PREPARE, DISMISS }
internal data class FoodReviewFeedback(val enabled: Boolean, val detail: String?)

/** LK-24/26: pending preparation/dismissal belongs to this offer, never a saved-food outcome. */
internal fun foodReviewFeedback(operation: FoodReviewOperation?, busy: Boolean): FoodReviewFeedback =
    FoodReviewFeedback(operation == null && !busy, when (operation) {
        FoodReviewOperation.PREPARE -> "Preparing review…"
        FoodReviewOperation.DISMISS -> "Dismissing…"
        null -> if (busy) "Wait for the current action to finish." else null
    })
