package com.piyushdoorwar.ahaarly.core.time

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatDayTest {
    private val sixth = LocalDate.of(2026, 12, 6)
    private val seventh = LocalDate.of(2026, 12, 7)
    private fun at(text: String, zone: String = "Asia/Kolkata"): ZonedDateTime = LocalDateTime.parse(text).atZone(ZoneId.of(zone))

    @Test fun `DC-03a the chat that started the day before is current until 04 00`() {
        assertEquals(sixth, ChatDay.of(at("2026-12-06T23:59")))
        assertEquals(sixth, ChatDay.of(at("2026-12-07T00:00")))
        assertEquals(sixth, ChatDay.of(at("2026-12-07T03:59:59")))
        assertEquals(seventh, ChatDay.of(at("2026-12-07T04:00")))
    }

    @Test fun `DC-03a food with no date in the current chat goes to the new date from midnight`() {
        assertEquals(sixth, ChatDay.foodDay(sixth, at("2026-12-06T23:59")))
        assertEquals(seventh, ChatDay.foodDay(sixth, at("2026-12-07T00:00")))
        assertEquals(seventh, ChatDay.foodDay(sixth, at("2026-12-07T03:59")))
        assertEquals("from 04:00 it is an earlier day's chat", sixth, ChatDay.foodDay(sixth, at("2026-12-07T04:00")))
    }

    @Test fun `DC-03a an earlier chat keeps its date and a chat with no day uses today`() {
        assertEquals(sixth.minusDays(3), ChatDay.foodDay(sixth.minusDays(3), at("2026-12-07T01:00")))
        assertEquals(seventh, ChatDay.foodDay(null, at("2026-12-07T01:00")))
        assertNull("no header date and no totals", ChatDay.foodDay(null, sixth, seventh))
    }

    @Test fun `DC-03a today's food finds the current chat and another day its own`() {
        assertEquals(sixth, ChatDay.chatFor(seventh, at("2026-12-07T01:00")))
        assertEquals(sixth, ChatDay.chatFor(sixth, at("2026-12-07T01:00")))
        assertEquals(seventh, ChatDay.chatFor(seventh, at("2026-12-07T04:00")))
        assertEquals(sixth.minusDays(9), ChatDay.chatFor(sixth.minusDays(9), at("2026-12-07T01:00")))
    }

    @Test fun `DC-03a the night the clocks change still turns at 04 00 local`() {
        assertEquals(LocalDate.of(2026, 10, 24), ChatDay.of(at("2026-10-25T03:59", "Europe/London")))
        assertEquals(LocalDate.of(2026, 10, 25), ChatDay.of(at("2026-10-25T04:00", "Europe/London")))
    }
}
