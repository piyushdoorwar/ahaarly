package com.piyushdoorwar.ahaarly.core.goal

import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.data.prefs.RETYPED_MEASURE
import com.piyushdoorwar.ahaarly.data.prefs.withSavedDates
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyFieldTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 22)
    private fun at(year: Int, month: Int, day: Int) = LocalDate.of(year, month, day).atTime(12, 0).toInstant(zone).toEpochMilli()
    private fun view(draft: String?, saved: Reading?, readings: List<Reading>) =
        BodyField.view(BodyKind.WEIGHT, draft, saved, readings, today, zone)
    private fun save(draft: String?, saved: Reading?, readings: List<Reading>) =
        BodyField.typedToSave(BodyKind.WEIGHT, draft, saved, readings)
    private val reading = Reading(72.4, at(2026, 12, 18))

    @Test fun `CG-23 a reading shows with its source and date`() {
        val view = view(null, null, listOf(reading))
        assertEquals("72.4", view.text)
        assertEquals(listOf("From Health Connect, 18 Dec"), view.lines)
        assertEquals("Weight, kilograms, 72.4, from Health Connect, 18 December", view.spoken)
    }

    @Test fun `CG-23 a newer typed value shows the older reading under it, with the year when not current`() {
        val view = view(null, Reading(75.0, at(2026, 12, 20)), listOf(Reading(72.0, at(2025, 12, 10))))
        assertEquals("75.0", view.text)
        assertEquals(listOf("Entered by you, 20 Dec",
            "Health Connect has 72.0 kg from 10 Dec 2025. Your newer entry is used."), view.lines)
    }

    @Test fun `CG-23 the date is the reading's own day in its recorded zone`() {
        val late = LocalDate.of(2026, 12, 18).atTime(20, 0).toInstant(zone).toEpochMilli()
        assertEquals("From Health Connect, 19 Dec", view(null, null, listOf(Reading(70.0, late, 19_800))).lines.single())
    }

    @Test fun `CG-24 untouched or retyped readings store nothing`() {
        assertEquals(BodyTyped(null), save(null, null, listOf(reading)))
        assertEquals(BodyTyped(null), save("72.4", null, listOf(reading)))
        assertEquals(BodyTyped(null), save("72,4", null, listOf(reading)))
        assertEquals(BodyTyped(60.0), save("72.4", Reading(60.0, 0), listOf(reading)))
    }

    @Test fun `CG-25 a newer reading takes over and the typed value stays stored`() {
        val typed = Reading(75.0, at(2026, 12, 10))
        assertEquals("72.4", view(null, typed, listOf(reading)).text)
        assertEquals(BodyTyped(75.0), save(null, typed, listOf(reading)))
    }

    @Test fun `CG-25 typing the hidden typed number again dates it now`() {
        val typed = Reading(75.0, at(2026, 12, 10))
        assertEquals(BodyTyped(75.0, retyped = true), save("75", typed, listOf(reading)))
        val previous = AboutMe(weightKg = 75.0, weightSavedAt = 1L)
        assertEquals(99L, withSavedDates(previous, AboutMe(weightKg = 75.0, weightSavedAt = RETYPED_MEASURE), 99L).weightSavedAt)
        assertEquals(1L, withSavedDates(previous, AboutMe(weightKg = 75.0), 99L).weightSavedAt)
    }

    @Test fun `CG-25 clearing a typed value removes it and says what Save will use`() {
        val typed = Reading(75.0, at(2026, 12, 20))
        assertEquals(BodyTyped(null), save("", typed, listOf(reading)))
        assertEquals("Saving will use Health Connect: 72.4 kg, 18 Dec", view("", typed, listOf(reading)).lines.single())
        assertEquals("Saving will remove your entry", view("", typed, emptyList()).lines.single())
    }

    @Test fun `CG-25 clearing a shown reading stores and removes nothing and restores on blur`() {
        val older = Reading(75.0, at(2026, 12, 10))
        assertEquals(BodyTyped(75.0), save("", older, listOf(reading)))
        val view = view("", older, listOf(reading))
        assertTrue(view.restoresOnBlur)
        assertTrue(view.lines.isEmpty())
    }

    @Test fun `CG-26 out of range readings ask for the value, an older in range one is used`() {
        assertEquals("Health Connect's reading is outside 30 to 250 kg. Enter your weight.",
            view(null, null, listOf(Reading(400.0, at(2026, 12, 18)))).lines.single())
        assertEquals("72.4", view(null, null, listOf(Reading(400.0, at(2026, 12, 19)), reading)).text)
        assertEquals("", view(null, null, emptyList()).text)
        assertTrue(view(null, null, emptyList()).lines.isEmpty())
    }
}
