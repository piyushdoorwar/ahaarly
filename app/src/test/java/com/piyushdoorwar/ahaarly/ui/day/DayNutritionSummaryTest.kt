package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.format.Numbers
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class DayNutritionSummaryTest {
    private val entry = FoodEntry(
        id = "a", date = "2026-12-10", eaten_at = 1, eaten_at_offset = 0,
        meal_type = "snack", name = "Fixture", brand = null, quantity = 1.0, unit = "g",
        kcal = 333.4, protein_g = .04, carbs_g = 2.0, fat_g = 1.0, fiber_g = null,
        nutrients = "{}", confidence = "high", note = null, proposal_message_id = null,
        status = "confirmed", created_at = 1, updated_at = 1,
    )

    @Test fun `ND-03 TS-01 FL-14 use only logged rows and sum before formatting`() {
        val rows = listOf(entry, entry.copy(id = "b", status = "synced"),
            entry.copy(id = "c", status = "sync_failed"),
            entry.copy(id = "d", status = "proposed"), entry.copy(id = "e", status = "pending_delete"))
        val summary = dayNutritionSummary(rows)
        assertEquals(1000.2, summary.kcal, .000001)
        assertEquals(.12, summary.protein, .000001)
        assertEquals("1,000", Numbers.text(summary.kcal, "kcal", Locale.US))
        assertEquals("0.1", Numbers.text(summary.protein, "g", Locale.US))
    }

    @Test fun `TS-01 macro segments are energy shares not gram shares and empty track has no segments`() {
        val summary = DayNutritionSummary(100.0, 10.0, 10.0, 10.0)
        assertEquals(listOf(40.0, 40.0, 90.0), summary.macroEnergy)
        assertEquals(40.0 / 170, summary.macroShares[0], .000001)
        assertEquals(90.0 / 170, summary.macroShares[2], .000001)
        assertEquals(1.0, summary.macroShares.sum(), .000001)
        assertEquals(listOf(0.0,0.0,0.0), dayNutritionSummary(emptyList()).macroShares)
    }

    @Test fun `LK-115 meal cards are in canonical order with chronological entries without proposals`() {
        val rows = listOf(entry.copy(id = "late", eaten_at = 30), entry.copy(id = "early", eaten_at = 10),
            entry.copy(id = "breakfast", meal_type = "breakfast"),
            entry.copy(id = "proposal", status = "proposed"), entry.copy(id = "deleting", status = "pending_delete"))
        val meals = foodLogMeals(rows)
        assertEquals(listOf(MealType.BREAKFAST, MealType.SNACK), meals.map { it.first })
        assertEquals(listOf("early", "late"), meals.last().second.map { it.id })
        assertTrue(foodLogMeals(emptyList()).isEmpty())
    }
}
