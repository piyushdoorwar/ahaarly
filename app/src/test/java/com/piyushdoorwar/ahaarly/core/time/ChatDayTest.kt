package com.piyushdoorwar.ahaarly.core.time

import com.piyushdoorwar.ahaarly.core.model.MealType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatDayTest {
    private val sixth = LocalDate.of(2026, 12, 6)
    private val seventh = LocalDate.of(2026, 12, 7)
    private fun at(text: String, zone: String = "Asia/Kolkata"): ZonedDateTime = LocalDateTime.parse(text).atZone(ZoneId.of(zone))

    @Test fun `NC-01 the new day's chat is current from midnight`() {
        assertEquals(sixth, ChatDay.of(at("2026-12-06T23:59")))
        assertEquals(seventh, ChatDay.of(at("2026-12-07T00:00")))
        assertEquals(seventh, ChatDay.of(at("2026-12-07T00:05")))
        assertEquals(seventh, ChatDay.of(at("2026-12-07T03:59")))
    }

    @Test fun `NC-01 the night the clocks change also turns at midnight`() {
        assertEquals(LocalDate.of(2026, 10, 24), ChatDay.of(at("2026-10-24T23:59", "Europe/London")))
        assertEquals(LocalDate.of(2026, 10, 25), ChatDay.of(at("2026-10-25T00:00", "Europe/London")))
    }

    @Test fun `NC-06 the open chat decides the day of food with no date`() {
        val now = at("2026-12-07T00:05")
        assertEquals("today's chat", seventh, ChatDay.foodDay(seventh, now))
        assertEquals("yesterday's chat", sixth, ChatDay.foodDay(sixth, now))
        assertEquals("an older chat", sixth.minusDays(3), ChatDay.foodDay(sixth.minusDays(3), now))
        assertEquals("a started chat", seventh, ChatDay.foodDay(null, now))
    }

    @Test fun `NC-08 DC-13 a past chat uses the usual time, or the stated time on that day`() {
        val now = at("2026-12-07T00:10")
        fun time(time: String?, meal: MealType) =
            EntryTime.resolve(ChatDay.foodDay(sixth, now), time?.let(LocalTime::parse), meal, now.toInstant(), now.zone).toLocalDateTime().toString()
        assertEquals("2026-12-06T23:30", time("23:30", MealType.DINNER))
        assertEquals("2026-12-06T20:30", time(null, MealType.DINNER))
        assertEquals("2026-12-06T12:00", time(null, MealType.UNKNOWN))
    }

    @Test fun `NC-09 nothing is filed after today when the clock or zone goes back`() {
        assertEquals(sixth, ChatDay.foodDay(seventh, at("2026-12-06T20:00", "America/New_York")))
    }

    @Test fun `NC-14 the note shows by kind of chat and names the day food goes to`() {
        assertEquals(sixth, ChatDay.noteDay(sixth, seventh))
        assertEquals(sixth.minusDays(9), ChatDay.noteDay(sixth.minusDays(9), seventh))
        assertNull("today's chat", ChatDay.noteDay(seventh, seventh))
        assertNull("a started chat", ChatDay.noteDay(null, seventh))
        assertEquals("NC-09 a chat dated after today", sixth, ChatDay.noteDay(seventh, sixth))
    }

    @Test fun `NC-06 a day chat is known by its ID`() {
        assertEquals(sixth, ChatDay.ofId(ChatDay.id(sixth)))
        assertNull(ChatDay.ofId("3a8b2b3e-0000-4000-8000-000000000000"))
        assertNull(ChatDay.ofId("day:soon"))
    }
}
