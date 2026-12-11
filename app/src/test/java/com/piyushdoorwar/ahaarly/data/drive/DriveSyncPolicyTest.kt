package com.piyushdoorwar.ahaarly.data.drive

import com.piyushdoorwar.ahaarly.data.db.PendingSyncChanges
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DriveSyncPolicyTest {
    private val open = SyncScheduleState("owner", true, false, true, PendingSyncChanges(1, 100L, 100L), true, true)

    @Test fun DS_07_foreground_changes_debounce_even_when_pending_count_does_not_increase() {
        val edit = open.copy(changes = PendingSyncChanges(1, 101L, 100L))
        assertEquals(SyncSchedulePlan(false, false), syncSchedulePlan(open, edit))
        assertEquals(30L, incrementalDelaySeconds(true, false))
        assertNull(syncSchedulePlan(edit, edit))
        val empty = open.copy(changes = PendingSyncChanges(0, null, null))
        assertEquals(SyncSchedulePlan(false, false), syncSchedulePlan(empty, open))
        assertNull(syncSchedulePlan(edit, open)) // an acknowledgement is not a new edit
    }

    @Test fun DS_07_open_background_and_connection_flush_immediately() {
        assertEquals(SyncSchedulePlan(true, false), syncSchedulePlan(open.copy(foreground = false), open))
        assertEquals(SyncSchedulePlan(true, false), syncSchedulePlan(open, open.copy(foreground = false)))
        assertEquals(SyncSchedulePlan(true, false), syncSchedulePlan(open.copy(connected = false), open))
        assertNull(syncSchedulePlan(open, open.copy(changes = PendingSyncChanges(0, null, null))))
    }

    @Test fun DS_16_first_snapshot_waits_for_unmetered_network_even_if_no_pending_rows() {
        val first = open.copy(initialComplete = false, changes = PendingSyncChanges(0, null, null))
        assertEquals(SyncSchedulePlan(true, true), syncSchedulePlan(null, first))
        assertTrue(initialSyncNeedsUnmetered(false, true))
        assertFalse(initialSyncNeedsUnmetered(false, false))
        assertFalse(initialSyncNeedsUnmetered(true, true))
    }

    @Test fun DS_15_18_new_history_schedules_full_backup_even_with_empty_outbox() {
        val clean = open.copy(changes = PendingSyncChanges(0, null, null), deviceId = "old")
        val reset = clean.copy(initialComplete = false, deviceId = "new")
        assertEquals(SyncSchedulePlan(true, true), syncSchedulePlan(clean, reset))
    }

    @Test fun DS_20_full_and_revoked_access_stop_automatic_work() {
        assertTrue(driveAutomaticBlocked(DriveFailure.FULL.message))
        assertTrue(driveAutomaticBlocked(DriveFailure.ACCESS.message))
        assertFalse(DriveFailure.FULL.retryable)
        assertFalse(DriveFailure.ACCESS.retryable)
        assertTrue(DriveFailure.UNAVAILABLE.retryable)
        assertFalse(driveAutomaticBlocked("No connection. Try again."))
        assertNull(syncSchedulePlan(open, open.copy(blocked = true)))
        assertEquals(SyncSchedulePlan(true, false), syncSchedulePlan(open.copy(blocked = true), open))
        assertNull(syncSchedulePlan(null, open.copy(started = false)))
    }

    @Test fun DS_19_overdue_depends_on_pending_changes_not_last_check() {
        val now = Instant.parse("2026-12-11T00:00:00Z")
        assertNull(incrementalOverdueSince(null, now))
        assertNull(incrementalOverdueSince(now.minusSeconds(72 * 3600L - 1).toEpochMilli(), now))
        val oldest = now.minusSeconds(72 * 3600L)
        assertEquals(oldest, incrementalOverdueSince(oldest.toEpochMilli(), now))
    }
}
