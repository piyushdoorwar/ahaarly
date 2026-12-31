package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.SavedServingIssue
import com.piyushdoorwar.ahaarly.core.model.savedServingIssue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedServingIssueTest {
    private val food = MyFood(name = "Test oat bar", portion = 1.0, unit = "bar",
        equivalent_amount = 40.0, equivalent_unit = "g",
        nutrients = mapOf("kcal" to 160.0, "protein_g" to 4.0, "carbs_g" to 24.0, "fat_g" to 5.0))

    @Test fun `LK-27 saved serving names the first blocker beside Review`() {
        assertEquals(SavedServingIssue.DETAILS, savedServingIssue(food.copy(nutrients = emptyMap()), 1.0, "bar"))
        for (amount in listOf(null, 0.0, -2.0))
            assertEquals(SavedServingIssue.AMOUNT, savedServingIssue(food, amount, "bar"))
        assertEquals(SavedServingIssue.UNIT, savedServingIssue(food, 1.0, "  "))
        assertEquals(SavedServingIssue.MEASURE, savedServingIssue(food, 1.0, "ml"))
        assertEquals(SavedServingIssue.NUTRITION, savedServingIssue(food, 100_000.0, "bar"))
        assertEquals("QR-07", SavedServingIssue.AMOUNT, savedServingIssue(food, 100_000.1, "bar"))
    }

    @Test fun `LK-27 saved serving accepts the saved unit and its equivalent`() {
        assertNull(savedServingIssue(food, 2.0, "bar"))
        assertNull(savedServingIssue(food, 60.0, " g "))
        assertNull(savedServingIssue(food, 0.5, "bar"))
    }
}
