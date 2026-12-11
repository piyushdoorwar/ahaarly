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

    @Test fun DS_10_errors_take_precedence() {
        assertEquals("Drive is full.", backupStatusText(status.copy(error = "Drive is full."), clean, true, now))
    }
}
