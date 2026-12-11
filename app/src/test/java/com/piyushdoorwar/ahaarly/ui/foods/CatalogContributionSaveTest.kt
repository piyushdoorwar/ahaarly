package com.piyushdoorwar.ahaarly.ui.foods

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogContributionSaveTest {
    private val food = MyFood(name = "Milk", barcode = "8901234567890",
        source = MyFoodSource.WEB_SEARCH, sourceUrl = "https://example.com/milk",
        portion = 100.0, unit = "ml", nutrients = mapOf("kcal" to 60.0))

    @Test fun SC_07_back_from_web_confirmation_retains_review_and_target() {
        val match = BarcodeMatch(food, savedId = "existing", webResult = true)
        val reviewed = food.copy(aliases = listOf("Milk bottle"), equivalent_amount = 200.0, equivalent_unit = "ml")
        val returned = reviewedWebMatch(match, reviewed)
        assertEquals(reviewed, returned.food)
        assertEquals("existing", returned.savedId)
        assertTrue(returned.webResult)
        assertEquals(food.sourceUrl, returned.food.sourceUrl)
    }

    @Test fun SC_07_LK_19_failed_contribution_keeps_input_for_retry() {
        val pending = FoodSaveAttempt().begin(food)
        val failed = pending.failed()
        assertFalse(failed.saving)
        assertNotNull(failed.error)
        assertEquals(food, failed.submitted)
        val retry = failed.begin(requireNotNull(failed.submitted))
        assertTrue(retry.saving)
        assertNull(retry.error)
        assertEquals(food, retry.submitted)
    }
}
