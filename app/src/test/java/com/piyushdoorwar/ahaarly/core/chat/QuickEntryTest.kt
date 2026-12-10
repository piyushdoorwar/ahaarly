package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.MyFood
import org.junit.Assert.*
import org.junit.Test

class QuickEntryTest {
    private val roti = FoodReference("roti", MyFood(name = "Roti", aliases = listOf("chapati"), portion = 1.0,
        unit = "piece", nutrients = mapOf("kcal" to 100.0, "protein_g" to 3.0, "carbs_g" to 18.0, "fat_g" to 2.0)))
    private fun read(text: String, foods: List<FoodReference> = listOf(roti), bottle: Double? = 800.0) =
        QuickEntry.read(text, foods, 250.0, bottle)
    @Test fun waterAndPresets() {
        for ((text, expected) in listOf("250 ml water" to 250.0, "1 L pani" to 1000.0,
            "one glass paani" to 250.0, "2 glasses of water" to 500.0, "my bottle" to 800.0, "half a bottle" to 400.0,
            "½ bottle" to 400.0, "1/2 bottle" to 400.0, "quarter bottle" to 200.0,
            "dedh glass water" to 375.0, "dhai glass water" to 625.0, "I drank 250 millilitres water" to 250.0)) {
            assertEquals(text, QuickRead(listOf(QuickItem.Water(expected)), true), read(text))
        }
        assertFalse(read("my bottle", bottle = null).complete)
        assertFalse(read("100001 ml water").complete)
        assertFalse(read("250 ml juice").complete)
        assertFalse(read("1 cup water").complete)
    }
    @Test fun statedNumbersAndMixedMeal() {
        val item = read("dinner 550 cal, 30 g protein, 60 g carbs").items.single() as QuickItem.Food
        assertEquals(MealType.DINNER, item.meal)
        assertEquals(mapOf("kcal" to 550.0, "protein_g" to 30.0, "carbs_g" to 60.0), item.values)
        val mixed = read("breakfast 2 chapati and 1 glass water")
        assertTrue(mixed.complete)
        assertEquals(2, mixed.items.size)
        val food = mixed.items.first() as QuickItem.Food
        assertEquals(MealType.BREAKFAST, food.meal)
        assertEquals(200.0, food.values.getValue("kcal"), 0.0)
        assertFalse(read("dinner 600 kcal, 10 g protein, 20 g protein").complete)
        assertFalse(read("30 g protein").complete)
    }
    @Test fun ambiguousOrUnsupportedNeverCreatesCompleteRead() {
        assertFalse(read("2 roti", listOf(roti, roti.copy(id = "second"))).complete)
        assertFalse(read("roti").complete)
        assertFalse(read("actually 3").complete)
        assertFalse(read("2 roti and rajma chawal at a wedding").complete)
        assertFalse(read("2 roti and").complete)
        assertFalse(read("100 g roti").complete)
        assertEquals(1, read("250 ml water and unknown").items.size)
        assertTrue(QuickEntry.examples(listOf(roti), 250.0, null).all { read(it).complete })
    }
}
