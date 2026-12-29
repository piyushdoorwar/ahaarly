package com.piyushdoorwar.ahaarly.core.time

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshPaceTest {
    private var clock = 1_000_000L
    private val pace = RefreshPace { clock }

    @Test fun `QR-13 a tab tour asks once a minute`() {
        var requests = 0
        repeat(12) { // Two minutes of moving between tabs, ten seconds apart.
            if (pace.due("me")) { requests++; pace.answered("me") }
            clock += 10_000
        }
        assertEquals(2, requests)
    }

    @Test fun `QR-13 a failure waits longer each time, up to 15 minutes, and an answer starts over`() {
        val waits = (1..6).map {
            pace.failed("me")
            var waited = 0L
            while (!pace.due("me")) { clock += 60_000; waited += 1 }
            waited
        }
        assertEquals(listOf(1L, 2L, 4L, 8L, 15L, 15L), waits)
        pace.answered("me")
        assertFalse(pace.due("me"))
        clock += 60_000
        assertTrue(pace.due("me"))
    }

    @Test fun `QR-13 another account and a clock set back never wait`() {
        pace.answered("me")
        assertTrue(pace.due("someone else"))
        clock -= 3_600_000
        assertTrue(pace.due("me"))
    }
}
