package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.data.db.PendingSyncChanges
import com.piyushdoorwar.ahaarly.data.drive.DriveStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class BackupStatusTextTest {
    private val now = Instant.parse("2026-12-11T12:00:00Z")
    private val clean = PendingSyncChanges(0, null, null)
    private val status = DriveStatus(initialSnapshotComplete = true, lastTime = now.toString())

    @Test fun DS_10_pending_records_override_last_success() {
        assertEquals("12 changes waiting to back up", backupStatusText(status, PendingSyncChanges(12, 100, 1), false, now))
        assertEquals("1 change waiting to back up", backupStatusText(status, PendingSyncChanges(1, 100, 100), false, now))
        assertEquals("Backing up…", backupStatusText(status, clean, true, now))
        assertEquals("Checking backup status…", backupStatusText(status, null, false, now))
    }

    @Test fun DS_10_relative_time_and_migration_state() {
        assertEquals("Backed up just now", backupStatusText(status, clean, false, now))
        assertEquals("Backed up 2 hours ago", backupStatusText(status.copy(lastTime = now.minusSeconds(7200).toString()), clean, false, now))
        assertEquals("First backup waiting for Wi-Fi or unmetered data", backupStatusText(status.copy(initialSnapshotComplete = false), clean, false, now))
    }

    @Test fun BK_24a_summary_does_not_claim_success_for_unverified_or_pending_work() {
        assertEquals("Backup is up to date · Backed up just now", backupDriveSummary(status, clean, now))
        assertEquals("1 change waiting to back up", backupDriveSummary(status, PendingSyncChanges(1, 100, 100), now))
        assertEquals("Checking backup status…", backupDriveSummary(status, null, now))
        assertEquals("Not backed up yet", backupDriveSummary(status.copy(lastTime = "invalid"), clean, now))
        assertEquals("Drive is full.", backupDriveSummary(status.copy(error = "Drive is full."), clean, now))
    }

    @Test fun DS_10_errors_take_precedence() {
        assertEquals("Drive is full.", backupStatusText(status.copy(error = "Drive is full."), clean, true, now))
    }

    @Test fun BK_14_a_later_successful_backup_replaces_an_earlier_manual_failure() {
        val failed = Instant.parse("2026-12-11T11:55:00Z")
        // The manual attempt failed at 11:55; the last success is 12:00, so the failure is old news.
        assertEquals(false, manualFailureStillCurrent(failed, now.toString()))
        // No success since the failure: it stays.
        assertEquals(true, manualFailureStillCurrent(failed, failed.minusSeconds(60).toString()))
        assertEquals(true, manualFailureStillCurrent(failed, null))
        assertEquals(true, manualFailureStillCurrent(failed, "invalid"))
        // A success at the same instant is not newer.
        assertEquals(true, manualFailureStillCurrent(failed, failed.toString()))
        // No recorded failure time: keep the message (nothing to compare).
        assertEquals(true, manualFailureStillCurrent(null, now.toString()))
    }
}
