package com.piyushdoorwar.ahaarly.ui.foods

import com.piyushdoorwar.ahaarly.core.model.MyFood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodSaveAttemptTest {
    @Test fun LK_19_failed_save_preserves_review_and_allows_retry() {
        val food = MyFood(name = "Cheese spread", portion = 100.0, unit = "g",
            nutrients = mapOf("kcal" to 218.25, "protein_g" to 12.0, "fat_g" to 0.0))
        val started = FoodSaveAttempt().begin(food)
        assertTrue(started.saving)
        val failed = started.failed()
        assertFalse(failed.saving)
        assertNotNull(failed.error)
        assertEquals(food, failed.submitted)
        val corrected = food.copy(brand = "Amul")
        val retry = failed.begin(corrected)
        assertTrue(retry.saving)
        assertNull(retry.error)
        assertEquals(corrected, retry.submitted)
        assertEquals(started.operationId, failed.operationId)
        assertEquals(started.operationId, retry.operationId)
        assertFalse(started.operationId == FoodSaveAttempt().operationId)
    }

    @Test fun LK_19_back_from_catalog_consent_does_not_discard_review() {
        val food = MyFood(name = "Milk", portion = 100.0, unit = "ml")
        val returned = FoodSaveAttempt().begin(food).returnedToReview()
        assertEquals(food, returned.submitted)
        assertFalse(returned.saving)
        assertNull(returned.error)
    }
}
