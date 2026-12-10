package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TurnOutcomesTest {
    @Test fun `OC-07 one receipt groups food by meal and folds a drink into its food`() {
        val chaach = FoodEntry(
            id = "chaach", date = "2026-12-10", eaten_at = 1, eaten_at_offset = 0,
            meal_type = "snack", name = "Chaach", brand = null, quantity = 250.0, unit = "mL",
            kcal = 109.0, protein_g = 13.0, carbs_g = 11.0, fat_g = 1.0, fiber_g = null, nutrients = "{}",
            confidence = "high", note = null, proposal_message_id = "turn", status = "synced",
            created_at = 1, updated_at = 1,
        )
        val fruit = chaach.copy(id = "fruit", name = "Banana")
        val fluid = DrinkEntry("linked", chaach.date, 1, 0, "Chaach", false, 250.0, foodEntryId = chaach.id)
        val water = fluid.copy(id = "water", label = "Water", foodEntryId = null, plainWater = true)
        val outcomes = loggedOutcomes(listOf(chaach, fruit), emptyList(), listOf(fluid, water), listOf(fluid))

        val foodRow = outcomes.foods.single()
        assertEquals(MealType.SNACK, foodRow.meal)
        assertEquals(listOf(chaach, fruit), foodRow.items.map(LoggedOutcomeItem::food))
        assertEquals(fluid, foodRow.items.first().fluid)
        assertNull(foodRow.items.last().fluid)
        assertEquals(listOf(water), outcomes.drinks)
    }
}
