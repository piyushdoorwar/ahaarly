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

    @Test fun `TS-03 and TS-05 day totals are four top-aligned columns with no target`() {
        val totals = source("ProposalUi.kt").substringAfter("fun DayTotals(").substringBefore("fun ProposalCard(")
        assertTrue(totals.contains("Text(\"Calories\""))
        assertTrue(totals.contains("Modifier.weight(1.4f)"))
        assertTrue(totals.contains("verticalAlignment = Alignment.Top"))
        assertFalse(totals.contains("calorieTarget"))
        assertFalse(totals.contains("\" / \$it\""))
        assertFalse(totals.contains("Text(\"kcal\""))
    }

    @Test fun `TS-05 protein carbs and fat are equal-width columns, green blue and orange`() {
        val totals = source("ProposalUi.kt").substringAfter("fun DayTotals(").substringBefore("fun ProposalCard(")
        assertTrue(totals.contains("listOf(colors.series3, colors.series1, colors.series2)"))
        val macros = totals.substringAfter("listOf(\"Protein\", \"Carbs\", \"Fat\")").substringBefore("Text(")
        assertTrue(macros.contains("Modifier.weight(1f)"))
        assertTrue(totals.contains("row.maxIntrinsicWidth("))
    }

    @Test fun `LK-10 status lines are only as tall as their text and sit 8dp above the reply`() {
        val steps = source("FinishedSteps.kt").substringAfter("fun FinishedSteps(")
        assertFalse(steps.contains("heightIn(min = 48.dp)"))
        assertTrue(steps.contains(".clickable(role = Role.Button"))
        val screen = source("DayScreen.kt")
        val done = screen.substringAfter("message.localDoneLine() != null").substringBefore("MessageBubble(")
        assertFalse(done.contains("heightIn(min = 48.dp)"))
        assertTrue(screen.contains("Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {\n                            val date = DayBoundary"))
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

    @Test fun `TS-06 the strip offers the log of its own day`() {
        assertEquals("Open food log for Tue 8 Dec", openDayLogLabel(LocalDate.of(2026, 12, 8)))
    }
}
