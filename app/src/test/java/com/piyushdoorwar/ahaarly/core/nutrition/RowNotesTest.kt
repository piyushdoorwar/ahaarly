package com.piyushdoorwar.ahaarly.core.nutrition

import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RowNotesTest {
    @Test fun `CF-18 energy of one item is questioned above 2,500 kcal only`() {
        assertNull(UnlikelyNumbers.food("Thali", 2_499.0, 80.0, 330.0, 95.0))
        assertNull(UnlikelyNumbers.food("Thali", 2_500.0, 80.0, 330.0, 95.0))
        assertEquals("2,900 kcal is a lot for one item. Check the amount.", UnlikelyNumbers.food("Thali", 2_900.0, 80.0, 400.0, 110.0))
    }

    @Test fun `CF-18 calories far from the macros are questioned, but not for alcohol or a sugar-free sweet`() {
        // 4 x 10 + 4 x 20 + 9 x 5 = 165
        assertNull("exactly 100 apart", UnlikelyNumbers.food("Poha", 265.0, 10.0, 20.0, 5.0))
        assertNull("over 100 apart but at 38%", UnlikelyNumbers.food("Poha", 266.0, 10.0, 20.0, 5.0))
        assertEquals(UnlikelyNumbers.MISMATCH, UnlikelyNumbers.food("Poha", 280.0, 10.0, 20.0, 5.0))
        assertNull("small foods differ a lot in percent", UnlikelyNumbers.food("Pickle", 60.0, 0.0, 1.0, 0.0))
        assertNull(UnlikelyNumbers.food("Red wine", 280.0, 0.0, 6.0, 0.0))
        assertEquals(UnlikelyNumbers.MISMATCH, UnlikelyNumbers.food("Non-alcoholic wine", 280.0, 0.0, 6.0, 0.0))
        assertNull("97 g of polyols and 241 kcal", UnlikelyNumbers.food("Sugar-free sweet", 241.0, 0.0, 97.0, 0.0))
        assertNull("a value that isn't known yet", UnlikelyNumbers.food("Poha", 280.0, null, 20.0, 5.0))
    }

    @Test fun `CF-18 one drink is questioned above 3 litres only`() {
        assertNull(UnlikelyNumbers.drink(3_000.0))
        assertEquals("3,500 mL is a lot for one drink. Check the amount.", UnlikelyNumbers.drink(3_500.0))
    }

    private val hour = 3_600_000L
    private val noon = 1_798_353_300_000L // 27 Dec 2026, 06:35 UTC, 12:05 in India
    private fun entry(name: String = "Idli", at: Long = noon, day: String = "2026-12-27") = RepeatLog.Entry(name, day, at, 19_800, 1.0, "bowl")

    @Test fun `CF-17 the same name on the same food day within two hours is pointed out`() {
        val row = entry()
        assertNotNull(RepeatLog.find(row, listOf(entry("idli ", noon + 2 * hour))))
        assertNull(RepeatLog.find(row, listOf(entry(at = noon + 2 * hour + 1))))
        assertNull(RepeatLog.find(row, listOf(entry(at = noon - hour, day = "2026-12-26"))))
        assertNull(RepeatLog.find(row, listOf(entry("Idli sambar"))))
        assertEquals("the nearest one", noon + hour / 2, RepeatLog.find(row, listOf(entry(at = noon - hour), entry(at = noon + hour / 2)))!!.at)
        assertEquals("You logged this at 12:05 (1 bowl).", RepeatLog.line(row, DateTimeFormatter.ofPattern("HH:mm")))
    }
}
