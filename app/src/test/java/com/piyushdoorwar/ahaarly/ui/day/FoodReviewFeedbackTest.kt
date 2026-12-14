package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.*
import org.junit.Test

class FoodReviewFeedbackTest {
    @Test fun `LK-24 LK-26 food review preparation and dismissal are distinct from global busy`() {
        assertEquals(FoodReviewFeedback(true, null), foodReviewFeedback(null, false))
        assertEquals(FoodReviewFeedback(false, "Wait for the current action to finish."), foodReviewFeedback(null, true))
        assertEquals(FoodReviewFeedback(false, "Preparing review…"), foodReviewFeedback(FoodReviewOperation.PREPARE, false))
        assertEquals(FoodReviewFeedback(false, "Dismissing…"), foodReviewFeedback(FoodReviewOperation.DISMISS, true))
    }
}
