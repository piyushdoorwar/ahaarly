package com.piyushdoorwar.ahaarly.core.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/** Tester's black-box checks for DH-35b and DH-35a (spec 17). Invented foods. */
class AppAddedDrinkAcceptanceTest {
    private fun food(name: String, quantity: Double = 200.0, unit: String = "ml", counts: Boolean? = null, new: Boolean = true) =
        ProposedFood(name, quantity, unit, counts, new)
    private fun add(f: ProposedFood, message: String = "had it", others: List<UnlinkedDrink> = emptyList(),
        replaced: List<ProposedFood> = emptyList()) = AddedDrink.missing(listOf(f), others, message, replaced)
    private fun volumes(f: ProposedFood) = add(f).map { it.volumeMl }

    @Test fun `DH-35b juice and milk get a drink of the amount in mL`() {
        assertEquals(listOf(200.0), volumes(food("Apple juice")))
        assertEquals(listOf(500.0), volumes(food("Milk", 0.5, "L")))
        for (u in listOf("ml", "mL", "ML", "millilitre", "milliliter", "millilitres", "Milliliters"))
            assertEquals(u, listOf(200.0), volumes(food("Apple juice", 200.0, u)))
        for (u in listOf("l", "L", "litre", "liter", "Litres", "liters"))
            assertEquals(u, listOf(1000.0), volumes(food("Milk", 1.0, u)))
    }

    @Test fun `DH-35b other units never get a row`() {
        for (u in listOf("g", "kg", "glass", "cup", "can", "bottle", "tbsp", "tsp", "spoon", "serving", "piece", "cl", ""))
            assertEquals(u, emptyList<Double>(), volumes(food("Apple juice", 1.0, u)))
    }

    @Test fun `DH-35b volume bounds`() {
        assertEquals(emptyList<Double>(), volumes(food("Apple juice", 0.0)))
        assertEquals(emptyList<Double>(), volumes(food("Apple juice", -5.0)))
        assertEquals(emptyList<Double>(), volumes(food("Apple juice", 100_001.0)))
        assertEquals(listOf(100_000.0), volumes(food("Apple juice", 100_000.0)))
        assertEquals(listOf(100_000.0), volumes(food("Apple juice", 100.0, "L")))
        assertEquals(emptyList<Double>(), volumes(food("Apple juice", 100.1, "L")))
    }

    @Test fun `DH-35b the spec's non-drinks and alcohol get none`() {
        for (name in listOf("Olive oil", "Honey", "Maple syrup", "Tomato ketchup", "Mint chutney", "Vinegar",
            "Orange squash concentrate", "Coconut milk", "Tomato soup", "Beer", "Red wine", "Whisky", "Rum and coke",
            "Lemon juice", "Lime juice", "Rose water", "Condensed milk", "Evaporated milk", "Milk powder", "Tea ice cream",
            "Ice cream shake", "Curd", "Dal", "Yogurt drink", "Chocolate milk sauce", "Ghee", "Salad dressing",
            "Curry", "Gravy", "Watermelon", "Milkfish", "Steak", "Teacake"))
            assertEquals(name, emptyList<Double>(), volumes(food(name)))
    }

    @Test fun `DH-35b common drinks get one`() {
        for (name in listOf("Orange juice", "Sugarcane juice", "Masala chai", "Green tea", "Black coffee", "Cold coffee",
            "Iced latte", "Cappuccino", "Buttermilk", "Chaas", "Sweet lassi", "Nimbu pani", "Jaljeera", "Thandai",
            "Banana smoothie", "Protein shake", "Coke", "Lemonade", "Sparkling water", "ORS", "Electrolyte drink",
            "Haldi doodh", "Kombucha", "Rose sharbat", "COCONUT WATER"))
            assertEquals(name, listOf(200.0), volumes(food(name)))
    }

    @Test fun `DH-35b plain water names only are plain water`() {
        for (name in listOf("Water", "plain water", "Drinking Water", "mineral water", "Warm water"))
            assertEquals(name, true, add(food(name)).single().plainWater)
        for (name in listOf("Coconut water", "Lemon water", "Apple juice"))
            assertEquals(name, false, add(food(name)).single().plainWater)
    }

    @Test fun `DH-35b saved food choice and corrections`() {
        assertEquals(listOf(250.0), volumes(food("Yuzu Orange", 250.0, counts = true)))
        assertEquals(emptyList<Double>(), volumes(food("Apple juice", counts = false)))
        assertEquals(emptyList<Double>(), volumes(food("Yuzu Orange", counts = null)))
        assertEquals(emptyList<Double>(), volumes(food("Apple juice", new = false)))
        assertEquals(emptyList<Double>(), volumes(food("Beer", counts = true)))
        assertEquals(emptyList<Double>(), volumes(food("Yuzu Orange", 1.0, "glass", counts = true)))
    }

    @Test fun `DH-35b a drink already in the proposal is not counted twice`() {
        fun n(name: String, water: Boolean, ml: Double) = add(food("Apple juice"), others = listOf(UnlinkedDrink(name, water, ml))).size
        assertEquals(0, n("Juice", false, 200.0))
        assertEquals(0, n("Juice", false, 300.0))
        assertEquals(0, n("Fresh apple juice", false, 150.0))
        assertEquals(0, n("Something else", false, 200.0))
        assertEquals(1, n("Water", true, 200.0))
        assertEquals(1, n("Coffee", false, 150.0))
        // One row covers one food only.
        val two = AddedDrink.missing(listOf(food("Apple juice"), food("Mango juice")), listOf(UnlinkedDrink("Juice", false, 200.0)), "x")
        assertEquals(1, two.size)
    }

    @Test fun `DH-35b saying no adds none for any food`() {
        for (m in listOf("200 ml juice, don't count it", "dont count the juice", "Do Not Count it", "no hydration please",
            "not in hydration", "DON\u2019T COUNT it"))
            assertEquals(m, 0, AddedDrink.missing(listOf(food("Apple juice"), food("Milk")), emptyList(), m).size)
        assertEquals(1, add(food("Apple juice"), "I counted two").size)
    }

    // [replaced] holds only the replaced card's foods that had no drink row switched On (public doc comment).
    @Test fun `DH-35b a replaced card does not bring the drink back`() {
        assertEquals(0, add(food("Apple juice", 300.0), replaced = listOf(food("Apple juice"))).size)
        assertEquals(0, add(food("apple juice", 1.0, "L"), replaced = listOf(food("Apple Juice"))).size)
        assertEquals(1, add(food("Apple juice"), replaced = listOf(food("Apple juice", 1.0, "glass"))).size)
        assertEquals(1, add(food("Milk"), replaced = listOf(food("Apple juice"))).size)
    }

    @Test fun `DH-35b the index points at the right food`() {
        val out = AddedDrink.missing(listOf(food("Toast", 2.0, "piece"), food("Milk", 250.0)), emptyList(), "x")
        assertEquals(listOf(1), out.map { it.foodIndex })
    }

    @Test fun `DH-35a no note for an amount in mL or L, note for a glass`() {
        fun note(name: String, q: Double, u: String) = FluidNote.applies(name, q, u, null, false, false)
        for (u in listOf("ml", "mL", "l", "L", "litre", "millilitres")) assertEquals(u, false, note("Apple juice", 1.0, u))
        for (u in listOf("glass", "cup", "can", "bottle")) assertEquals(u, true, note("Apple juice", 1.0, u))
    }
}
