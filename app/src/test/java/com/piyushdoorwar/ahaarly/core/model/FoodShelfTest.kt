package com.piyushdoorwar.ahaarly.core.model

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FoodShelfTest {
    private fun food(id: String, name: String, brand: String? = null, vararg aliases: String) =
        FoodReference(id, MyFood(name = name, brand = brand, portion = 1.0, unit = "piece", aliases = aliases.toList(), nutrients = mapOf("kcal" to 120.0)))
    private val nine = listOf("Idli", "Éclair", "dosa", "Banana", "Upma", "Poha", "Roti", "Khichdi", "Apple").mapIndexed { i, name -> food("f$i", name) }
    private val ten = nine + food("f9", "Zucchini")

    private fun shelf(foods: List<FoodReference>, logged: List<String> = emptyList(), query: String = "") = FoodShelf.arrange(foods, logged, query, Locale.ENGLISH)

    @Test fun `MF-21 recent foods come newest first above A to Z, from ten foods on`() {
        val logged = listOf("f6", "f1", "f6", "gone", "f0", "f3", "f4", "f8")
        assertEquals(emptyList<String>(), shelf(nine, logged).recent.map { it.id })
        assertEquals(listOf("f6", "f1", "f0", "f3", "f4"), shelf(ten, logged).recent.map { it.id })
        assertEquals(listOf("Apple", "Banana", "dosa", "Éclair", "Idli", "Khichdi", "Poha", "Roti", "Upma", "Zucchini"), shelf(ten, logged).all.map { it.food.name })
    }

    @Test fun `MF-21 a search has no groups and ranks the start of the name, then any word, then the rest`() {
        val foods = ten + food("a", "Jowar roti") + food("b", "Chapati", null, "Roti plain") + food("c", "Biscuit", "Rotimax") + food("d", "Carotisserie mix")
        val found = shelf(foods, listOf("f6"), "roti")
        assertEquals(emptyList<FoodReference>(), found.recent)
        assertEquals(listOf("Roti", "Biscuit", "Chapati", "Jowar roti", "Carotisserie mix"), found.all.map { it.food.name })
        assertEquals(emptyList<FoodReference>(), shelf(foods, query = "pasta").all)
    }

    @Test fun `MF-20 the same name, brand and size is noticed, a near match and a barcode item are not`() {
        val saved = listOf(food("r", "Roti"), food("b", "Oat bar", "Brandless"))
        val new = MyFood(name = " roti ", portion = 1.0, unit = "roti", nutrients = mapOf("kcal" to 110.0))
        assertEquals("r", SameFood.find(new, saved)!!.id)
        assertNull(SameFood.find(new.copy(name = "Roti with ghee"), saved))
        assertNull(SameFood.find(new.copy(name = "Oat bar"), saved))
        assertNull(SameFood.find(new.copy(size = "Large"), saved))
        assertNull(SameFood.find(new.copy(barcode = "8901234567894"), saved))
        assertEquals("Saved: 1 piece, 120 kcal", SameFood.line("Saved", saved[0].food))
        assertEquals("New: 1 roti, 110 kcal", SameFood.line("New", new))
    }

    @Test fun `MF-20 an update keeps what only the saved food knows`() {
        val saved = MyFood(name = "Roti", portion = 1.0, unit = "piece", aliases = listOf("Chapati"), ingredients = "Atta", counts_in_hydration = false,
            equivalent_amount = 40.0, equivalent_unit = "g", nutrients = mapOf("kcal" to 120.0))
        val merged = SameFood.update(saved, MyFood(name = "Roti", portion = 1.0, unit = "piece", nutrients = mapOf("kcal" to 110.0)))
        assertEquals(listOf("Chapati"), merged.aliases)
        assertEquals("Atta", merged.ingredients)
        assertEquals(40.0, merged.equivalent_amount!!, 0.0)
        assertEquals(110.0, merged.nutrients.getValue("kcal"), 0.0)
        assertNull("another portion has another weight", SameFood.update(saved, merged.copy(unit = "roti", equivalent_amount = null, equivalent_unit = null)).equivalent_amount)
    }
}
