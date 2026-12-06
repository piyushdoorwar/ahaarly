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

    @Test fun `DC-03 midnight still belongs to the previous date`() =
        assertEquals(LocalDate.of(2026, 12, 6), dayAt("2026-12-07T00:00"))

    @Test fun `DC-03 three fifty-nine still belongs to the previous date`() =
        assertEquals(LocalDate.of(2026, 12, 6), dayAt("2026-12-07T03:59:59"))

    @Test fun `DC-03 four am starts the new date`() =
        assertEquals(LocalDate.of(2026, 12, 7), dayAt("2026-12-07T04:00"))

    @Test fun `DC-03 day after a spring-forward night spans 23 hours`() {
        // UK clocks go forward at 01:00 on 2026-03-29; the 28th runs 04:00 to 04:00 next day.
        val start = DayBoundary.startOf(LocalDate.of(2026, 3, 28), london)
        val end = DayBoundary.endExclusive(LocalDate.of(2026, 3, 28), london)
        assertEquals(23L, java.time.Duration.between(start, end).toHours())
        assertEquals(LocalDate.of(2026, 3, 28), dayAt("2026-03-29T02:30", london))
    }

    @Test fun `DC-03 day after a fall-back night spans 25 hours`() {
        // UK clocks go back at 02:00 on 2026-10-25.
        val start = DayBoundary.startOf(LocalDate.of(2026, 10, 24), london)
        val end = DayBoundary.endExclusive(LocalDate.of(2026, 10, 24), london)
        assertEquals(25L, java.time.Duration.between(start, end).toHours())
    }
}
