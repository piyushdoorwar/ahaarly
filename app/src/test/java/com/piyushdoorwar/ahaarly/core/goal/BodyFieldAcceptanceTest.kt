package com.piyushdoorwar.ahaarly.core.goal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Tester's black-box checks for spec 41 CG-23..CG-26, written from the spec only. */
class BodyFieldAcceptanceTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 22)

    private fun at(day: String, time: String = "12:00", z: ZoneId = zone) =
        LocalDateTime.parse("${day}T$time").atZone(z).toInstant().toEpochMilli()

    private fun r(value: Double, day: String, time: String = "12:00") = Reading(value, at(day, time))

    private fun weight(draft: String? = null, saved: Reading? = null, vararg readings: Reading) =
        BodyField.view(BodyKind.WEIGHT, draft, saved, readings.toList(), today, zone)

    private fun height(draft: String? = null, saved: Reading? = null, vararg readings: Reading) =
        BodyField.view(BodyKind.HEIGHT, draft, saved, readings.toList(), today, zone)

    private fun toSave(draft: String?, saved: Reading? = null, vararg readings: Reading) =
        BodyField.typedToSave(BodyKind.WEIGHT, draft, saved, readings.toList())

    private val reading = r(72.4, "2026-12-18")

    @Test fun `CG-23 reading in force shows value, source line and spoken text`() {
        val v = weight(null, null, reading)
        assertEquals("72.4", v.text)
        assertEquals(listOf("From Health Connect, 18 Dec"), v.lines)
        assertTrue(v.showsReading)
        assertEquals("Weight, kilograms, 72.4, from Health Connect, 18 December", v.spoken)
    }

    @Test fun `CG-23 height has one decimal only when not zero`() {
        assertEquals("172", height(null, null, r(172.0, "2026-12-18")).text)
        assertEquals("172.5", height(null, null, r(172.5, "2026-12-18")).text)
        assertEquals("172", height(null, null, r(172.04, "2026-12-18")).text)
    }

    @Test fun `CG-23 typed value in force, with the older differing reading named`() {
        val v = weight(null, r(75.0, "2026-12-15"), r(72.0, "2026-12-10"))
        assertEquals("75", v.text.removeSuffix(".0"))
        assertEquals(
            listOf("Entered by you, 15 Dec", "Health Connect has 72.0 kg from 10 Dec. Your newer entry is used."),
            v.lines,
        )
        assertFalse(v.showsReading)
    }

    @Test fun `CG-23 no second line when the older reading does not differ at one decimal`() {
        assertEquals(listOf("Entered by you, 15 Dec"), weight(null, r(72.0, "2026-12-15"), r(72.0, "2026-12-10")).lines)
        assertEquals(listOf("Entered by you, 15 Dec"), weight(null, r(72.0, "2026-12-15"), r(72.04, "2026-12-10")).lines)
    }

    @Test fun `CG-23 neither is empty with no line`() {
        val v = weight()
        assertEquals("", v.text)
        assertTrue(v.lines.isEmpty())
        assertFalse(v.showsReading)
    }

    @Test fun `CG-23 year added outside the current year`() {
        assertEquals(listOf("From Health Connect, 31 Dec 2025"), weight(null, null, r(70.0, "2025-12-31")).lines)
        assertEquals(listOf("From Health Connect, 1 Jan"), weight(null, null, r(70.0, "2026-01-01")).lines)
        assertEquals(listOf("Entered by you, 2 Mar 2024"), weight(null, r(70.0, "2024-03-02")).lines)
    }

    @Test fun `CG-23 reading date is its own recorded day, else the phone zone`() {
        // 2026-12-17T20:00Z is 18 Dec in +05:30 and 17 Dec in UTC.
        val ms = at("2026-12-17", "20:00", ZoneId.of("UTC"))
        val utc = ZoneId.of("UTC")
        val recorded = BodyField.view(BodyKind.WEIGHT, null, null, listOf(Reading(70.0, ms, 19800)), today, utc)
        val phone = BodyField.view(BodyKind.WEIGHT, null, null, listOf(Reading(70.0, ms)), today, utc)
        assertEquals(listOf("From Health Connect, 18 Dec"), recorded.lines)
        assertEquals(listOf("From Health Connect, 17 Dec"), phone.lines)
    }

    @Test fun `CG-24 an untouched or retyped shown reading stores nothing`() {
        assertNull(toSave(null, null, reading).value)
        for (same in listOf("72.4", "72.40", "072.4", "72.42")) {
            assertNull("typed $same", toSave(same, null, reading).value)
        }
        assertNull(toSave("72", null, r(72.0, "2026-12-18")).value)
        assertNull(toSave("72.4", null, r(72.44, "2026-12-18")).value)
    }

    @Test fun `CG-24 a changed number is stored`() {
        assertEquals(72.5, toSave("72.5", null, reading).value!!, 0.0)
        assertEquals(75.0, toSave("75", null, reading).value!!, 0.0)
        assertEquals(30.0, toSave("30", null, reading).value!!, 0.0)
        assertEquals(250.0, toSave("250", null).value!!, 0.0)
    }

    @Test fun `CG-25 newer wins and the hidden typed value returns`() {
        val saved = r(75.0, "2026-12-15", "09:00")
        val later = r(71.0, "2026-12-15", "09:01")
        assertEquals("71", weight(null, saved, later).text.removeSuffix(".0"))
        assertTrue(weight(null, saved, later).showsReading)
        assertEquals("75", weight(null, saved).text.removeSuffix(".0"))
        // hidden value is kept by a Save that does not touch the field
        assertEquals(75.0, toSave(null, saved, later).value!!, 0.0)
        assertFalse(toSave(null, saved, later).retyped)
        assertEquals(75.0, toSave("71", saved, later).value!!, 0.0)
        assertFalse(toSave("71", saved, later).retyped)
    }

    @Test fun `CG-25 untouched typed value keeps its date`() {
        val t = toSave(null, r(75.0, "2026-12-15"), r(72.0, "2026-12-10"))
        assertEquals(75.0, t.value!!, 0.0)
        assertFalse(t.retyped)
    }

    @Test fun `CG-25 emptying a typed value removes it and says what Save will use`() {
        val saved = r(75.0, "2026-12-20")
        assertEquals("", weight("", saved, reading).text)
        assertEquals(listOf("Saving will use Health Connect: 72.4 kg, 18 Dec"), weight("", saved, reading).lines)
        assertEquals(listOf("Saving will remove your entry"), weight("", saved).lines)
        assertNull(toSave("", saved, reading).value)
        assertNull(toSave("", saved).value)
    }

    @Test fun `CG-25 emptying a shown reading removes nothing and it returns on blur`() {
        val v = weight("", null, reading)
        assertEquals("", v.text)
        assertTrue(v.restoresOnBlur)
        assertNull(toSave("", null, reading).value)
        // a hidden typed value survives emptying the shown reading
        val saved = r(75.0, "2026-12-15")
        assertTrue(weight("", saved, reading).restoresOnBlur)
        assertEquals(75.0, toSave("", saved, reading).value!!, 0.0)
    }

    @Test fun `CG-26 newest in-range reading is shown`() {
        val v = weight(null, null, r(400.0, "2026-12-20"), reading, r(70.0, "2026-12-01"))
        assertEquals("72.4", v.text)
        assertEquals(listOf("From Health Connect, 18 Dec"), v.lines)
    }

    @Test fun `CG-26 range bounds are used`() {
        for (v in listOf("30", "250")) assertEquals("$v.0", weight(null, null, r(v.toDouble(), "2026-12-18")).text)
        for (v in listOf("120", "230")) assertEquals(v, height(null, null, r(v.toDouble(), "2026-12-18")).text)
    }

    @Test fun `CG-26 every reading out of range and nothing typed`() {
        val w = weight(null, null, r(29.9, "2026-12-18"), r(250.1, "2026-12-10"))
        assertEquals("", w.text)
        assertEquals(listOf("Health Connect's reading is outside 30 to 250 kg. Enter your weight."), w.lines)
        val h = height(null, null, r(1.72, "2026-12-18"))
        assertEquals("", h.text)
        assertEquals(listOf("Health Connect's reading is outside 120 to 230 cm. Enter your height."), h.lines)
    }

    @Test fun `CG-26 typed text is never replaced by a reading`() {
        for (draft in listOf("8", "80", "80.", "abc")) assertEquals(draft, weight(draft, null, reading).text)
    }
}
