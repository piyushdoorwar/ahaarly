package com.piyushdoorwar.ahaarly.data.db

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EstimateNoticeTest {
    private fun food(source: String) = FoodEntry(
        id = source, date = "2026-12-08", eaten_at = 1796715000000L, eaten_at_offset = 19800,
        meal_type = "lunch", name = "Invented roti", brand = null, quantity = 1.0, unit = "piece",
        kcal = 120.0, protein_g = 2.0, carbs_g = 18.0, fat_g = 3.0, fiber_g = 1.0,
        nutrients = "{}", confidence = "high", note = null, source = source,
        proposal_message_id = if (source == "claude") "ai-message" else null,
        created_at = 1L, updated_at = 1L,
    )

    @Test fun `CF-14 AI and mixed proposals show the note`() {
        assertTrue(needsEstimateNotice(listOf(food("claude"))))
        assertTrue(needsEstimateNotice(listOf(food("manual"), food("claude"), food("my_food"))))
        assertTrue(needsEstimateNotice(listOf(food("claude").copy(status = "synced"))))
    }

    @Test fun `CF-14 manual saved and catalog values do not show the note`() {
        assertFalse(needsEstimateNotice(emptyList()))
        for (source in listOf("manual", "my_food", "barcode")) {
            assertFalse(needsEstimateNotice(listOf(food(source))))
        }
        assertFalse(needsEstimateNotice(listOf(food("manual"), food("my_food"), food("barcode"))))
    }

    @Test fun `CF-14 Claude corrections disclose newly estimated nutrients`() {
        for (source in listOf("manual", "my_food", "barcode")) {
            val original = food(source)
            val estimate = food("claude").copy(kcal = 160.0)
            assertEquals("claude", original.sourceAfterClaudeEdit(estimate))
            assertEquals(source, original.sourceAfterClaudeEdit(food("claude").copy(meal_type = "dinner")))
            assertEquals("my_food", original.sourceAfterClaudeEdit(food("my_food").copy(kcal = 160.0)))
        }
    }

    @Test fun `CF-14 distinguishes chat drinks from manual and linked saved-food drinks`() {
        val drink = DrinkEntry("drink", "2026-12-08", 1796715000000L, 19800, "Water", true, 250.0)
        assertFalse(needsEstimateNotice(emptyList(), listOf(drink)))
        assertTrue(needsEstimateNotice(emptyList(), listOf(drink.copy(proposalMessageId = "ai-message"))))
        assertFalse(needsEstimateNotice(listOf(food("my_food")), listOf(
            drink.copy(proposalMessageId = "ai-message", foodEntryId = "my_food"),
        )))
    }
}
