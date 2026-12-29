package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrinkChangeTest {
    private val today = LocalDate.parse("2026-12-10")
    private fun change(volume: Double? = null, date: String? = null, time: String? = null, linked: Boolean = false) =
        validateDrinkChange(volume, date, time, linked, today, 250.0, today, LocalTime.of(14, 0))
    private fun valid(result: SkillValidation<DrinkChange>) = (result as SkillValidation.Valid).payload
    private fun codes(result: SkillValidation<DrinkChange>) = (result as SkillValidation.Invalid).errors.map(SkillIssue::code)

    @Test fun `SK-68 a volume or a time alone changes only itself and says what it was`() {
        assertEquals(DrinkChange("250 mL, 14:00", volumeMl = 500.0), valid(change(500.0)))
        assertEquals(DrinkChange("250 mL, 14:00", time = "09:30"), valid(change(time = "09:30")))
        assertEquals("the same day is no change", null, valid(change(500.0, "2026-12-10")).date)
        assertEquals(DrinkChange("250 mL, 14:00, Thu 10 Dec", date = "2026-12-09"), valid(change(date = "2026-12-09")))
    }

    @Test fun `SK-68 a drink linked to a food takes a volume only`() {
        assertTrue(valid(change(500.0, linked = true)).volumeOnly)
        assertEquals(listOf("linked_drink"), codes(change(time = "09:30", linked = true)))
    }

    @Test fun `SK-68 SK-13 a missing or impossible change goes back to Claude`() {
        assertEquals(listOf("missing_change"), codes(change()))
        for (volume in listOf(0.0, -1.0, Double.NaN, 100_001.0)) assertEquals(listOf("invalid_volume"), codes(change(volume)))
        assertEquals(listOf("invalid_date"), codes(change(date = "2026-12-11")))
        assertEquals(listOf("invalid_date"), codes(change(date = "yesterday")))
        assertEquals(listOf("invalid_time"), codes(change(time = "2 pm")))
    }

    @Test fun `SK-67 the log names each drink and the day's fluids`() {
        val text = Lookups.foodLog(listOf(
            Lookups.LogDay("2026-12-09", null, emptyList()),
            Lookups.LogDay("2026-12-10", "- lunch: Invented cola", listOf(
                Lookups.LogDrink("w", "Water", 250.0, LocalTime.of(14, 0), null),
                Lookups.LogDrink("c", "Invented cola", 330.0, LocalTime.of(13, 0), "food-1")))))
        assertTrue(text.startsWith("2026-12-09: nothing logged\n2026-12-10:\n- lunch"))
        assertTrue(text.contains("- drink: Water 250 ml | 14:00 [drink w]\n"))
        assertTrue(text.contains("[drink c] of [entry food-1]"))
        assertTrue(text.endsWith("fluids_ml 580"))
    }

    @Test fun `SK-67 LT-03 at the limit food rows stay and drinks fall back to the total`() {
        val drinks = List(40) { Lookups.LogDrink("invented-drink-id-$it", "Water", 100.0, LocalTime.of(9, 0), null) }
        val foods = "- lunch: Invented dal ".repeat(120)
        val text = Lookups.foodLog(listOf(Lookups.LogDay("2026-12-10", foods, drinks)))
        assertTrue(text.contains(foods) && text.endsWith("fluids_ml 4000"))
        assertFalse(text.contains("drink:"))
        assertTrue(text.length <= Lookups.RESULT_LIMIT)
    }
}
