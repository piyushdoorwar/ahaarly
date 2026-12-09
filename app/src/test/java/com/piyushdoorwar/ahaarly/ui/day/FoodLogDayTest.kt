package com.piyushdoorwar.ahaarly.ui.day

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class FoodLogDayTest {
    @Test fun `FL-02 the fixed heading labels the opening day`() {
        val today = LocalDate.of(2026, 12, 9)
        assertEquals("Today", foodLogDayLabel(today, today))
        assertEquals("Yesterday", foodLogDayLabel(today.minusDays(1), today))
        assertEquals("Sat, 5 Dec", foodLogDayLabel(today.minusDays(4), today))
    }

    @Test fun `FL-12 affected chat buttons skip the fixed day and collapse duplicates`() {
        val day = LocalDate.of(2026, 12, 9)
        assertEquals(listOf(day.minusDays(2), day.minusDays(1)),
            otherAffectedDays(listOf("2026-12-07", "2026-12-07", "2026-12-08", "2026-12-09"), day))
    }
}
