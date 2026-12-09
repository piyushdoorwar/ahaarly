package com.piyushdoorwar.ahaarly.data.drive

import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DriveStatusTest {
    private val since = Instant.parse("2026-12-06T12:00:00Z")
    private val due = since + Duration.ofDays(3)

    @Test fun `BK-14 warns at 72 hours and lets connection errors take precedence`() {
        val connected = DriveStatus(owner = "fixture", backupExpectedSince = since.toString())
        assertNull(connected.overdueSince(due.minusMillis(1)))
        assertEquals(since, connected.overdueSince(due))
        assertNull(connected.copy(error = "No connection.").overdueSince(due))
        assertNull(connected.copy(owner = null).overdueSince(due))
    }

    @Test fun `BK-14 a successful unchanged check refreshes backup health without changing upload time`() {
        val checkedAt = due.minus(Duration.ofHours(1))
        val legacy = DriveStatus(owner = "fixture", lastTime = since.toString())
        assertEquals(since, legacy.overdueSince(due))
        val checked = legacy.copy(lastVerifiedAt = checkedAt.toString())
        assertNull(checked.overdueSince(due))
        assertEquals(checkedAt, checked.overdueSince(checkedAt + Duration.ofDays(3)))
        assertNull(DriveStatus(owner = "fixture").overdueSince(due))
    }
}
