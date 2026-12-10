package com.piyushdoorwar.ahaarly.core.model

import com.piyushdoorwar.ahaarly.data.db.LoggedFoodName
import com.piyushdoorwar.ahaarly.data.db.eligibleForSuggestion
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MyFoodSuggestionTest {
    private val food = MyFood(name = "Café Oats", portion = 1.0, unit = "bowl", nutrients = mapOf(
        "kcal" to 200.0, "protein_g" to 10.0, "carbs_g" to 32.0, "fat_g" to 4.0,
    ))

    @Test
    fun `MF-11 suggests an unbranded meal on the third normalized match`() {
        val twice = listOf(LoggedFoodName("cafe-oats", 1), LoggedFoodName("CAFE OATS", 1), LoggedFoodName("Plain oats", 10))
        assertFalse(food.eligibleForSuggestion(emptySet(), twice))
        assertTrue(food.eligibleForSuggestion(emptySet(), twice + LoggedFoodName("Café Oats", 1)))
    }

    @Test
    fun `MF-11 suggests a valid branded food once eligible and skips saved or invalid food`() {
        val branded = food.copy(brand = "Invented Foods", size = "200 g")
        assertTrue(branded.eligibleForSuggestion(emptySet(), emptyList()))
        assertFalse(branded.eligibleForSuggestion(setOf(folded(branded.label)), emptyList()))
        assertFalse(branded.copy(nutrients = emptyMap()).eligibleForSuggestion(emptySet(), emptyList()))
    }
}
