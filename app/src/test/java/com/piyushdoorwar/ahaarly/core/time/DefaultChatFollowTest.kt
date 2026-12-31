package com.piyushdoorwar.ahaarly.core.time

import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DC-03a, QR-01: the default chat changes while the app stays open. */
class DefaultChatFollowTest {
    private val eighth = LocalDate.of(2026, 12, 8)
    private val ninth = eighth.plusDays(1)

    @Test fun `DC-03a an open default chat gives way when the new one starts, once`() {
        val follow = DefaultChatFollow()
        assertFalse("03:59", follow.moves(eighth, eighth, eighth, 1, idle = true))
        assertTrue("04:00", follow.moves(eighth, ninth, eighth, 1, idle = true))
        assertFalse(follow.moves(ninth, ninth, ninth, 2, idle = true))
    }

    @Test fun `DC-03a it waits while something is under way in the chat`() {
        val follow = DefaultChatFollow()
        assertFalse(follow.moves(eighth, ninth, eighth, 1, idle = false))
        assertFalse(follow.moves(ninth, ninth, eighth, 1, idle = false))
        assertTrue(follow.moves(ninth, ninth, eighth, 1, idle = true))
    }

    @Test fun `DC-03a a chat I opened myself stays, also yesterday's own chat`() {
        val follow = DefaultChatFollow()
        assertFalse("a named chat", follow.moves(eighth, ninth, null, 1, idle = true))
        assertFalse("an older day", follow.moves(eighth, ninth, eighth.minusDays(3), 1, idle = true))
        assertFalse(follow.moves(eighth, ninth, eighth, 4, idle = false))
        assertFalse("opened again from the list", follow.moves(ninth, ninth, eighth, 5, idle = true))
    }

    @Test fun `QR-01 a clock put back before the chat moved leaves it where it is`() {
        val follow = DefaultChatFollow()
        assertFalse(follow.moves(eighth, ninth, eighth, 1, idle = false))
        assertFalse(follow.moves(ninth, eighth, eighth, 1, idle = true))
        assertTrue("and moves on the next time", follow.moves(eighth, ninth, eighth, 1, idle = true))
    }
}
