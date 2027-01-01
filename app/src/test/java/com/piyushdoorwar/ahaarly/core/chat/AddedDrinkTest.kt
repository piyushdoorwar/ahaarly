package com.piyushdoorwar.ahaarly.core.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class AddedDrinkTest {
    private fun food(name: String, quantity: Double = 200.0, unit: String = "ml", counts: Boolean? = null,
        newWithoutDrink: Boolean = true) = ProposedFood(name, quantity, unit, counts, newWithoutDrink)

    private fun added(vararg foods: ProposedFood, others: List<UnlinkedDrink> = emptyList(), message: String = "",
        replaced: List<ProposedFood> = emptyList()) =
        AddedDrink.missing(foods.toList(), others, message, replaced).map { it.foodIndex to it.volumeMl }

    @Test fun `DH-35b a drink in mL or L with no row gets its volume`() {
        assertEquals(listOf(0 to 200.0, 1 to 500.0), added(food("Apple juice"), food("Milk", 0.5, "L")))
        listOf("ML", "millilitres", "Milliliter").forEach { assertEquals(it, listOf(0 to 200.0), added(food("Lassi", unit = it))) }
        listOf("l", "Litre", "liters").forEach { assertEquals(it, listOf(0 to 1000.0), added(food("Chaas", 1.0, it))) }
        assertEquals(listOf(0 to 100_000.0), added(food("Water", 100.0, "L")))
    }

    @Test fun `DH-35b no row for other foods, alcohol, other units or a volume outside DH-10`() {
        listOf("Olive oil", "Honey", "Maple syrup", "Tomato ketchup", "Mint chutney", "Vinegar", "Orange squash concentrate",
            "Coconut milk", "Tomato soup", "Beer", "Lemon juice", "Lime juice", "Rose water", "Condensed milk",
            "Milk powder", "Ice tea cream", "Rum cola", "Watermelon").forEach {
            assertEquals(it, emptyList<Any>(), added(food(it)))
        }
        listOf("g", "glass", "cup", "can", "bottle", "tbsp", "serving", "kg").forEach {
            assertEquals(it, emptyList<Any>(), added(food("Apple juice", unit = it)))
        }
        assertEquals(emptyList<Any>(), added(food("Apple juice", 0.0)))
        assertEquals(emptyList<Any>(), added(food("Apple juice", 100_001.0)))
    }

    @Test fun `DH-35b plurals, soft drink names, sweet lime juice and iced tea or coffee count`() {
        listOf("Sweet lime juice", "Fruit juices", "Soft drinks", "Thums Up", "ThumsUp", "Limca", "Sprite", "Fanta",
            "Mirinda", "Maaza", "Frooti", "7Up", "7 Up", "7-Up", "Mountain Dew", "Appy Fizz", "Red Bull", "Ice tea",
            "Iced tea", "Ice coffee", "Lemonade", "Nimbu pani").forEach { assertEquals(it, listOf(0 to 200.0), added(food(it))) }
        listOf("Lime juice", "Lemon juice", "Tea ice cream", "Coffee syrups", "Milk powders", "Tea sauces", "Soups drink",
            "Slice", "Sting").forEach { assertEquals(it, emptyList<Any>(), added(food(it))) }
    }

    @Test fun `DH-35b a saved food On counts whatever its name, Off never, Not set by its name`() {
        assertEquals(listOf(0 to 250.0), added(food("Yuzu Orange", 250.0, counts = true)))
        assertEquals(emptyList<Any>(), added(food("Apple juice", counts = false)))
        assertEquals(emptyList<Any>(), added(food("Yuzu Orange")))
        assertEquals(emptyList<Any>(), added(food("Invented beer", counts = true)))
    }

    @Test fun `DH-35b a correction or a food with its drink gets nothing`() {
        assertEquals(emptyList<Any>(), added(food("Apple juice", newWithoutDrink = false)))
    }

    @Test fun `DH-35b a drink already in the proposal is not added twice`() {
        assertEquals(emptyList<Any>(), added(food("Apple juice"), others = listOf(UnlinkedDrink("Juice", false, 150.0))))
        assertEquals(emptyList<Any>(), added(food("Juice"), others = listOf(UnlinkedDrink("Apple juice", false, 150.0))))
        assertEquals(emptyList<Any>(), added(food("Apple juice"), others = listOf(UnlinkedDrink("Drink", false, 200.0))))
        assertEquals(listOf(0 to 200.0), added(food("Apple juice"), others = listOf(UnlinkedDrink("Water", true, 200.0))))
        // One row covers one food only, and the name match comes first.
        assertEquals(listOf(1 to 200.0), added(food("Apple juice"), food("Apple juice"),
            others = listOf(UnlinkedDrink("Apple juice", false, 200.0))))
        assertEquals(listOf(0 to 200.0), added(food("Apple juice"), food("Milk"),
            others = listOf(UnlinkedDrink("Milk", false, 200.0))))
    }

    @Test fun `DH-35b saying not to count it adds none`() {
        listOf("200 ml juice, don't count it", "Don\u2019t count the juice", "dont count", "DO NOT COUNT it",
            "no hydration please", "not in hydration").forEach {
            assertEquals(it, emptyList<Any>(), added(food("Apple juice"), food("Milk"), message = it))
        }
    }

    @Test fun `DH-35b a replacement does not bring back a drink left out`() {
        assertEquals(emptyList<Any>(), added(food("Apple juice", 250.0), replaced = listOf(food("apple juice"))))
        assertEquals(listOf(0 to 250.0), added(food("Apple juice", 250.0), replaced = listOf(food("Apple juice", 1.0, "glass"))))
        assertEquals(listOf(0 to 200.0), added(food("Milk"), replaced = listOf(food("Apple juice"))))
    }

    @Test fun `DH-35b plain water only for the plain water names`() {
        fun plain(name: String) = AddedDrink.missing(listOf(food(name)), emptyList(), "").single().plainWater
        listOf("Water", "plain water", "Drinking water", "Mineral water", "Warm water").forEach { assertEquals(it, true, plain(it)) }
        listOf("Sparkling water", "Lemon water", "Milk").forEach { assertEquals(it, false, plain(it)) }
    }
}
