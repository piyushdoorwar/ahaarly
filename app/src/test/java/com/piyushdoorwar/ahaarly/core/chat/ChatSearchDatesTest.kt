package com.piyushdoorwar.ahaarly.core.chat

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSearchDatesTest {
    private val today = LocalDate.of(2026, 12, 10)
    private val search = ChatSearchDates(Locale.US)
    private val first = LocalDate.of(2026, 12, 1)

    @Test fun `MN-02 matches the entire date with numeric or named months`() {
        val dates = listOf(first, LocalDate.of(2026, 12, 11), LocalDate.of(2026, 1, 12), today)
        for (query in listOf("2026-12-01", "01/12/2026", "1 Dec 2026", "1 December 2026", "Dec 1, 2026", search.label(first))) {
            assertEquals(query, listOf(first), dates.filter { search.matches(it, query, today) })
        }
        assertFalse(search.matches(first, "31/11/2026", today))
        assertTrue(search.matches(today, "today", today))
    }

    @Test fun `MN-02 matches daily food day and manual creation date as shown`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val createdAt = Instant.parse("2026-11-30T20:00:00Z").toEpochMilli()
        val daily = chatHistoryDate(first, Instant.parse("2026-12-02T06:00:00Z").toEpochMilli(), zone)
        val manual = chatHistoryDate(null, createdAt, zone)

        assertEquals(first, daily)
        assertEquals(first, manual)
        assertTrue(listOf(daily, manual).all { search.matches(it, "1 December 2026", today) })
    }
}
