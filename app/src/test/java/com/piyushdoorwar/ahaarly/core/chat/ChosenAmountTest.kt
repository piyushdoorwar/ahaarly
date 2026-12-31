package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.plan.PlanEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChosenAmountTest {
    private val food = MyFood(name = "Invented dal", portion = 1.0, unit = "cup", equivalent_amount = 85.0, equivalent_unit = "g",
        nutrients = mapOf("kcal" to 162.75, "protein_g" to 9.0, "carbs_g" to 20.0, "fat_g" to 0.0, "sodium" to 310.0))
    private val cup = LoggedAmount(1.0, "cup")
    private fun edit(to: LoggedAmount, edited: Map<String, Double> = food.nutrients, typedBefore: Set<String> = emptySet(),
        opened: Map<String, Double> = food.nutrients, from: LoggedAmount = cup, saved: MyFood = food) =
        ChosenAmount.recalculated(saved, opened, edited, typedBefore, from, to)

    @Test fun `CF-21 the card opens at the last amount, else at the saved serving`() {
        assertEquals(LoggedAmount(2.5, "cup"), ChosenAmount.opening(food, LoggedAmount(2.5, "cup")))
        assertEquals(LoggedAmount(170.0, "g"), ChosenAmount.opening(food, LoggedAmount(170.0, " g ")))
        assertEquals(cup, ChosenAmount.opening(food, null))
    }

    @Test fun `CF-21 a last amount that no longer passes the checks gives the saved serving`() {
        assertEquals("a unit that no longer converts", cup, ChosenAmount.opening(food, LoggedAmount(1.0, "ladle")))
        assertEquals("above 100,000", cup, ChosenAmount.opening(food, LoggedAmount(100_001.0, "g")))
        assertEquals("out of range now", cup, ChosenAmount.opening(food, LoggedAmount(90_000.0, "cup")))
        assertNull("CF-25", ChosenAmount.opening(food.copy(nutrients = emptyMap()), null))
    }

    @Test fun `CF-22 chips never compound, scale every nutrient and keep zero at zero`() {
        val one = ChosenAmount(1.0, food.nutrients)
        val half = one.copy(scale = 2.0).copy(scale = 0.5)
        assertEquals(0.5, half.shownQuantity, 0.0)
        assertEquals(food.nutrients.mapValues { it.value / 2 }, half.shownValues)
        assertEquals(0.0, half.shownValues.getValue("fat_g"), 0.0)
        assertEquals(food.nutrients, half.copy(scale = 1.0).shownValues)
    }

    @Test fun `CF-22 a linked drink follows the chip, and an edited volume becomes its own 1x`() {
        val one = ChosenAmount(1.0, food.nutrients).withDrink(250.0)
        assertEquals(500.0, one.copy(scale = 2.0).shownDrinkMl!!, 0.0)
        // At 2x the volume was changed from 500 to 400 mL.
        assertEquals(100.0, one.copy(scale = 2.0).withDrink(400.0).copy(scale = 0.5).shownDrinkMl!!, 0.0)
        assertNull(one.withDrink(null).copy(scale = 2.0).shownDrinkMl)
    }

    @Test fun `CF-22 the chips are read as an amount`() {
        assertEquals(listOf("Amount, half", "Amount, three quarters", "Amount, 1 time", "Amount, 1 and a half times", "Amount, 2 times"),
            PlanEdit.scales.map(PlanEdit::spokenAmount))
    }

    @Test fun `CF-23 170 g of a food saved as 1 cup of 85 g gives two cups`() {
        assertEquals(food.nutrients.mapValues { it.value * 2 }, edit(LoggedAmount(170.0, "g")))
        assertEquals("and back", food.nutrients, edit(cup, edited = food.nutrients.mapValues { it.value * 2 },
            opened = food.nutrients.mapValues { it.value * 2 }, from = LoggedAmount(170.0, "g")))
    }

    @Test fun `CF-23 CF-03 a nutrient typed now keeps its figure and one typed before scales`() {
        val now = edit(LoggedAmount(170.0, "g"), edited = food.nutrients + ("kcal" to 200.0))
        assertEquals(200.0, now.getValue("kcal"), 0.0)
        assertEquals(18.0, now.getValue("protein_g"), 0.0)
        val card = food.nutrients + ("kcal" to 200.0)
        val later = edit(LoggedAmount(170.0, "g"), edited = card, opened = card, typedBefore = setOf("kcal"))
        assertEquals(400.0, later.getValue("kcal"), 0.0)
        assertEquals(18.0, later.getValue("protein_g"), 0.0)
    }

    @Test fun `CF-23 the saved food as it is now gives the values, and an untouched amount changes nothing`() {
        val changed = food.copy(nutrients = mapOf("kcal" to 100.0, "protein_g" to 5.0, "carbs_g" to 10.0, "fat_g" to 1.0, "iron" to 2.0))
        assertEquals(changed.nutrients.mapValues { it.value * 2 }, edit(LoggedAmount(2.0, "cup"), saved = changed))
        assertEquals(food.nutrients, edit(LoggedAmount(1.0, " cup "), saved = changed))
    }

    @Test fun `CF-23 a value cleared in the editor stays unknown`() {
        assertNull(edit(LoggedAmount(2.0, "cup"), edited = food.nutrients - "sodium")["sodium"])
    }

    @Test fun `CF-22 CF-23 the linked drink follows a change of amount or unit`() {
        val milk = food.copy(equivalent_amount = 250.0, equivalent_unit = "ml")
        assertEquals(500.0, ChosenAmount.drinkMl(milk, 250.0, cup, LoggedAmount(2.0, "cup"))!!, 0.0)
        assertEquals(500.0, ChosenAmount.drinkMl(milk, 250.0, cup, LoggedAmount(500.0, "ml"))!!, 0.0)
        assertEquals("a volume I set scales", 400.0, ChosenAmount.drinkMl(milk, 200.0, cup, LoggedAmount(2.0, "cup"))!!, 0.0)
        assertEquals("deleted food", 500.0, ChosenAmount.drinkMl(null, 250.0, cup, LoggedAmount(2.0, "cup"))!!, 0.0)
        assertNull(ChosenAmount.drinkMl(null, 250.0, cup, LoggedAmount(2.0, "glass")))
    }
}
