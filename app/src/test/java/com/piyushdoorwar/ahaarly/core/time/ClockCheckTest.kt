package com.piyushdoorwar.ahaarly.core.time

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockCheckTest {
    private val mumbai = ZoneId.of("Asia/Kolkata")
    private val london = ZoneId.of("Europe/London")
    private val built = LocalDate.of(2027, 1, 5)
    private fun at(text: String, zone: ZoneId = mumbai): Instant = LocalDateTime.parse(text).atZone(zone).toInstant()

    @Test fun `QR-01 a clock a year back is noticed, with or without entries`() {
        assertTrue(ClockCheck.looksWrong(at("2026-02-10T09:00"), mumbai, built, null))
        assertTrue(ClockCheck.looksWrong(at("2027-02-10T09:00"), mumbai, built, at("2028-02-10T09:00")))
    }

    @Test fun `QR-01 an hour back, a day forward and the build day itself say nothing`() {
        val newest = at("2027-02-10T09:00")
        assertFalse(ClockCheck.looksWrong(at("2027-02-10T08:00"), mumbai, built, newest))
        assertFalse(ClockCheck.looksWrong(at("2027-02-11T09:00"), mumbai, built, newest))
        assertFalse(ClockCheck.looksWrong(at("2027-01-05T00:05"), mumbai, built, null))
        assertFalse("exactly 24 hours", ClockCheck.looksWrong(at("2027-02-09T09:00"), mumbai, built, newest))
        assertTrue(ClockCheck.looksWrong(at("2027-02-09T08:59"), mumbai, built, newest))
    }

    @Test fun `QR-01 Mumbai to London at one in the morning stays in one food day and is not a wrong clock`() {
        val now = at("2027-02-11T01:00")
        assertEquals(LocalDate.of(2027, 2, 10), DayBoundary.dayOf(now, mumbai))
        assertEquals("the same date, twice, is one food day", LocalDate.of(2027, 2, 10), DayBoundary.dayOf(now, london))
        assertFalse(ClockCheck.looksWrong(now, london, built, now))
    }

    @Test fun `QR-01 the night the clocks change keeps its food day`() {
        // London goes from 02:00 back to 01:00 on 31 October 2027.
        val before = Instant.parse("2027-10-31T00:30:00Z")
        val after = Instant.parse("2027-10-31T01:30:00Z")
        assertEquals(LocalDate.of(2027, 10, 30), DayBoundary.dayOf(before, london))
        assertEquals(LocalDate.of(2027, 10, 30), DayBoundary.dayOf(after, london))
        assertFalse(ClockCheck.looksWrong(after, london, built, before))
    }
}
