package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnMotionTest {
    @Test fun `LK-66 a sent message enters once and older messages never replay`() {
        val entrances = TurnEntrances(openedAt = 1_000)
        assertFalse(entrances.claim("old", createdAt = 999))
        assertTrue(entrances.claim("sent", createdAt = 1_200))
        assertFalse(entrances.claim("sent", createdAt = 1_200))
    }

    @Test fun `LK-67 earlier chunks stay drawn while only the newest fades`() {
        assertEquals(0, settledLength(previousTarget = 0, length = 12))
        assertEquals(12, settledLength(previousTarget = 12, length = 30))
        assertEquals(5, settledLength(previousTarget = 12, length = 5))
    }
}
