package com.piyushdoorwar.ahaarly.core.time

import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** NC-04, QR-01: the day turns while the app stays open. */
class DefaultChatFollowTest {
    private val eighth = LocalDate.of(2026, 12, 8)
    private val ninth = eighth.plusDays(1)
    private val follow = DefaultChatFollow()

    private fun tick(previous: LocalDate, current: LocalDate, open: LocalDate?, revision: Long = 1, idle: Boolean = true,
        used: Boolean = false, returned: Boolean = false) =
        follow.waits(previous, current, open, revision) && follow.moves(revision, idle, used, returned)

    @Test fun `NC-04 the open day chat gives way at midnight, once`() {
        assertFalse("23:59", tick(eighth, eighth, eighth))
        assertTrue("00:00", tick(eighth, ninth, eighth))
        assertFalse(tick(ninth, ninth, ninth, revision = 2))
    }

    @Test fun `NC-04 it gives way when I come back after midnight`() {
        assertTrue(tick(eighth, ninth, eighth, returned = true))
    }

    @Test fun `NC-04 a reply, sheet, dictation or draft holds it, and it moves once that is gone`() {
        assertFalse(tick(eighth, ninth, eighth, idle = false))
        assertFalse(tick(ninth, ninth, eighth, idle = false))
        assertFalse("also on coming back", tick(ninth, ninth, eighth, idle = false, returned = true))
        assertTrue(tick(ninth, ninth, eighth))
    }

    @Test fun `NC-04 a chat I have used since midnight stays until I come back to the app`() {
        assertFalse(tick(eighth, ninth, eighth, used = true))
        assertFalse(tick(ninth, ninth, eighth, used = true))
        assertTrue(tick(ninth, ninth, eighth, used = true, returned = true))
    }

    @Test fun `NC-04 a chat I opened myself is never left, also yesterday's own chat`() {
        assertFalse("a started chat", tick(eighth, ninth, null))
        assertFalse("an older day", tick(eighth, ninth, eighth.minusDays(3)))
        assertFalse(tick(eighth, ninth, eighth, revision = 4, idle = false))
        assertFalse("opened again from the list", tick(ninth, ninth, eighth, revision = 5))
        assertFalse("also on coming back", tick(ninth, ninth, eighth, revision = 5, returned = true))
    }

    @Test fun `NC-09 the chat dated after today gives way when the date goes back`() {
        assertTrue(tick(ninth, eighth, ninth))
    }

    @Test fun `QR-01 a clock put back before the chat moved leaves it where it is`() {
        assertFalse(tick(eighth, ninth, eighth, idle = false))
        assertFalse(tick(ninth, eighth, eighth))
        assertTrue("and moves on the next time", tick(eighth, ninth, eighth))
    }
}
