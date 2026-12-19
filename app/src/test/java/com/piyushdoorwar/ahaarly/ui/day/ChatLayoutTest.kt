package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatLayoutTest {
    private fun source(path: String): String {
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui/day/$path"
        return listOf(File(relative), File("app", relative)).first { it.isFile }.readText()
    }

    private val day = LocalDate.of(2026, 12, 15)
    private fun drink(date: String) = DrinkEntry(id = "d1", date = date, consumedAt = 0, offsetSeconds = 0,
        label = "Water", plainWater = true, volumeMl = 250.0)

    @Test fun `TS-03 day totals are four top-aligned columns with the target after the kcal figure`() {
        val totals = source("ProposalUi.kt").substringAfter("fun DayTotals(").substringBefore("fun ProposalCard(")
        assertTrue(totals.contains("Text(\"Calories\""))
        assertTrue(totals.contains("Modifier.weight(1.4f)"))
        assertTrue(totals.contains("verticalAlignment = Alignment.Top"))
        assertTrue(totals.contains("\" / \$it\""))
        assertFalse(totals.contains("\"of \${"))
        assertFalse(totals.contains("Text(\"kcal\""))
    }

    @Test fun `Spec 14 a proposed drink shows its date only when it differs from the food day`() {
        assertEquals("250 mL", drinkDetail(drink("2026-12-15"), day))
        assertEquals("250 mL · Sat 12 Dec", drinkDetail(drink("2026-12-12"), day))
        assertEquals("250 mL", drinkDetail(drink("2026-12-12"), null))
    }

    @Test fun `FU-06 the time joins the follow-up row only when that row shows`() {
        assertTrue(followUpsCarryTime(hasReceipt = true, loggedFoods = 2, standaloneDrinks = 0, showsMealPlan = false))
        assertTrue(followUpsCarryTime(hasReceipt = true, loggedFoods = 0, standaloneDrinks = 1, showsMealPlan = false))
        assertFalse(followUpsCarryTime(hasReceipt = false, loggedFoods = 2, standaloneDrinks = 0, showsMealPlan = false))
        assertFalse(followUpsCarryTime(hasReceipt = true, loggedFoods = 0, standaloneDrinks = 0, showsMealPlan = false))
        assertFalse(followUpsCarryTime(hasReceipt = true, loggedFoods = 1, standaloneDrinks = 0, showsMealPlan = true))
        val screen = source("DayScreen.kt")
        assertTrue(screen.contains("time = message.created_at.takeIf { timeOnFollowUps }"))
        assertTrue(screen.contains("if (!timeOnFollowUps) Box("))
    }
}
