package com.piyushdoorwar.ahaarly.core.time

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class DayBoundaryTest {
    private val kolkata = ZoneId.of("Asia/Kolkata")
    private val london = ZoneId.of("Europe/London")

    private fun dayAt(text: String, zone: ZoneId = kolkata) =
        DayBoundary.dayOf(LocalDateTime.parse(text).atZone(zone).toInstant(), zone)

    @Test fun `DC-03 late evening is the same date`() =
        assertEquals(LocalDate.of(2026, 12, 6), dayAt("2026-12-06T23:59"))

    @Test fun `DC-03 midnight starts the new date`() {
        assertEquals(LocalDate.of(2026, 12, 7), dayAt("2026-12-07T00:00"))
        assertEquals(LocalDate.of(2026, 12, 7), dayAt("2026-12-07T03:59:59"))
        assertEquals(LocalDate.of(2026, 12, 7), dayAt("2026-12-07T04:00"))
    }

    @Test fun `DC-03 a spring-forward day spans 23 hours`() {
        val day = LocalDate.of(2026, 3, 29) // UK clocks go forward at 01:00.
        assertEquals(23L, hours(day, london))
        assertEquals(day, dayAt("2026-03-29T02:30", london))
        assertEquals(day.minusDays(1), dayAt("2026-03-28T23:59", london))
    }

    @Test fun `DC-03 a fall-back day spans 25 hours`() = assertEquals(25L, hours(LocalDate.of(2026, 10, 25), london))

    @Test fun `DC-03 a day whose midnight is skipped starts at its first moment`() {
        val cairo = ZoneId.of("Africa/Cairo") // Clocks go from 00:00 to 01:00 on 24 April 2026.
        val day = LocalDate.of(2026, 4, 24)
        val start = DayBoundary.startOf(day, cairo)
        assertEquals("2026-04-24T01:00", start.toLocalDateTime().toString())
        assertEquals(day, DayBoundary.dayOf(start.toInstant(), cairo))
        assertEquals(day.minusDays(1), DayBoundary.dayOf(start.toInstant().minusMillis(1), cairo))
    }

    @Test fun `DH-05a summaries and the calorie goal ask for local midnights`() {
        val (from, to) = DayBoundary.localBounds(LocalDate.of(2026, 4, 24)..LocalDate.of(2026, 4, 30))
        assertEquals("2026-04-24T00:00", from.toString())
        assertEquals("2026-05-01T00:00", to.toString())
    }

    private fun hours(day: LocalDate, zone: ZoneId) =
        java.time.Duration.between(DayBoundary.startOf(day, zone), DayBoundary.endExclusive(day, zone)).toHours()
}
