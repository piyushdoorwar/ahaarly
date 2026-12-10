package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class SavedFoodCardTest {
    private val oats = FoodReference("11111111-aaaa", MyFood(name = "Oats", brand = "Fixture A", size = "500 g",
        aliases = listOf("Porridge oats"), portion = 100.0, unit = "g",
        nutrients = mapOf("kcal" to 380.0, "protein_g" to 12.0, "carbs_g" to 65.0,
            "fat_g" to 7.0, "fiber_g" to 0.0, "sodium" to 5.0)))
    private val other = oats.copy(id = "22222222-bbbb", food = oats.food.copy(brand = "Fixture B", aliases = listOf("Rolled oats")))

    @Test fun `SK-61 only unique exact references names and aliases match`() {
        assertEquals(SavedFoodCardMatch.Found(oats), matchSavedFoodCard("11111111", listOf(oats, other)))
        assertEquals(SavedFoodCardMatch.Found(oats), matchSavedFoodCard(oats.id, listOf(oats, other)))
        assertEquals(SavedFoodCardMatch.Found(oats), matchSavedFoodCard("  PORRIDGE OATS ", listOf(oats, other)))
        assertEquals(SavedFoodCardMatch.Found(oats), matchSavedFoodCard("Oats", listOf(oats)))
        val ambiguous = matchSavedFoodCard("Oats", listOf(oats, other)) as SavedFoodCardMatch.Rejected
        assertTrue(ambiguous.reason.contains("11111111"))
        assertTrue(ambiguous.reason.contains("22222222"))
        assertTrue(ambiguous.reason.contains("ask_choice"))
        assertTrue(matchSavedFoodCard("oat", listOf(oats)) is SavedFoodCardMatch.Rejected)
        assertTrue(matchSavedFoodCard("1111", listOf(oats)) is SavedFoodCardMatch.Rejected)
        assertTrue(matchSavedFoodCard("", listOf(oats)) is SavedFoodCardMatch.Rejected)
        assertTrue(matchSavedFoodCard("Oats", listOf(oats.copy(food = MyFood(name = "Oats")))) is SavedFoodCardMatch.Rejected)
    }

    @Test fun `SK-61 duplicate short reference rejects rather than guessing`() {
        val collision = other.copy(id = "11111111-bbbb")
        assertTrue(matchSavedFoodCard("11111111", listOf(oats, collision)) is SavedFoodCardMatch.Rejected)
        assertEquals(SavedFoodCardMatch.Found(oats), matchSavedFoodCard(oats.id, listOf(oats, collision)))
    }

    @Test fun `SK-62 snapshot round trips and present zero differs from absent nutrient`() {
        val details = ActionDetails("Saved food", targets = listOf(EntryTarget(oats.id, oats.food.label)), savedFood = oats.food)
        val restored = Json.decodeFromString<ActionDetails>(Json.encodeToString(details))
        assertEquals(details, restored)
        val values = savedFoodValues(requireNotNull(restored.savedFood)).toMap()
        assertEquals(oats.food.nutrients.size, values.size)
        assertEquals("12 g", values[NutrientCatalog["protein_g"]!!.label])
        assertEquals("0 g", values[NutrientCatalog["fiber_g"]!!.label])
        assertFalse(NutrientCatalog.all.filter { it.key !in oats.food.nutrients }.any { it.label in values })
        assertTrue(savedFoodCardText(oats.food).contains(oats.food.serving))
        assertNull(Json.decodeFromString<ActionDetails>("""{"title":"old card"}""").savedFood)
    }
}
