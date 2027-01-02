package com.piyushdoorwar.ahaarly.core.time

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Black-box cases for spec 49, written from the spec only. */
class MidnightChatAcceptanceTest {
    private val mumbai = ZoneId.of("Asia/Kolkata")
    private fun day(text: String): LocalDate = LocalDate.parse(text)
    private fun at(text: String, zone: ZoneId = mumbai): ZonedDateTime = LocalDateTime.parse(text).atZone(zone)
    private val newYear = day("2027-01-01")

    @Test fun `NC-01 the chat turns at midnight, not at four`() {
        assertEquals(day("2026-12-31"), ChatDay.of(at("2026-12-31T23:59:59")))
        listOf("00:00", "00:05", "03:59", "04:00", "23:59").forEach {
            assertEquals(it, newYear, ChatDay.of(at("2027-01-01T$it")))
        }
        assertEquals(day("2028-02-29"), ChatDay.of(at("2028-02-29T00:00")))
    }

    @Test fun `NC-01 the phone's own zone decides, also on clock change days`() {
        val moment = at("2027-01-01T00:05")
        assertEquals(day("2026-12-31"), ChatDay.of(moment.withZoneSameInstant(ZoneId.of("Europe/London"))))
        assertEquals(newYear, ChatDay.of(moment.withZoneSameInstant(ZoneId.of("Pacific/Kiritimati"))))
        val berlin = ZoneId.of("Europe/Berlin")
        listOf("2026-03-29", "2026-10-25").forEach { date ->
            assertEquals(day(date).minusDays(1), ChatDay.of(at("${date}T00:00", berlin).minusMinutes(1)))
            assertEquals(day(date), ChatDay.of(at("${date}T00:00", berlin)))
            assertEquals(day(date), ChatDay.of(at("${date}T23:59", berlin)))
        }
    }

    @Test fun `NC-06 a day chat files on its own day and a started chat files today`() {
        listOf("2027-01-01", "2026-12-31", "2026-06-02", "2024-02-29").forEach {
            assertEquals(day(it), ChatDay.foodDay(day(it), newYear))
        }
        assertEquals(newYear, ChatDay.foodDay(null, newYear))
    }

    @Test fun `NC-09 a chat dated after today files today and its note names today`() {
        listOf("2027-01-02", "2027-12-31").forEach {
            assertEquals(newYear, ChatDay.foodDay(day(it), newYear))
            assertEquals(newYear, ChatDay.noteDay(day(it), newYear))
        }
    }

    @Test fun `NC-14 only a chat of another day has a note`() {
        assertEquals(day("2026-12-31"), ChatDay.noteDay(day("2026-12-31"), newYear))
        assertEquals(day("2025-01-01"), ChatDay.noteDay(day("2025-01-01"), newYear))
        assertNull(ChatDay.noteDay(newYear, newYear))
        assertNull(ChatDay.noteDay(null, newYear))
    }

    @Test fun `NC-19 a drink saved after midnight keeps the day and time its editor opened with`() {
        val filed = ChatDay.filedAt(day("2026-12-31"), at("2026-12-31T23:59"), at("2027-01-01T00:01"))
        assertEquals(at("2026-12-31T23:59").toLocalDateTime(), filed.toLocalDateTime())
    }

    @Test fun `NC-09 NC-19 on either side of midnight a drink lands on its day and never after now`() {
        val opened = at("2026-12-31T23:59")
        val now = at("2027-01-01T00:01")
        listOf("2027-01-01", "2026-12-31").forEach {
            val filed = ChatDay.filedAt(day(it), opened, now)
            assertEquals(day(it), filed.toLocalDate())
            assertFalse("$it is not after now", filed.isAfter(now))
        }
    }
}
