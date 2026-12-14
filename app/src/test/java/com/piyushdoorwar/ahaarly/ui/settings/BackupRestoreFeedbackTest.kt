package com.piyushdoorwar.ahaarly.ui.settings

import org.junit.Assert.*
import org.junit.Test

class BackupRestoreFeedbackTest {
    @Test fun `BK-05a LK-27 reviewed restore is blocked with a reason until available`() {
        assertNull(restoreBlockReason(canRestore = true, busy = false))
        assertEquals("Wait for the current chat or save to finish before restoring.",
            restoreBlockReason(canRestore = false, busy = false))
        assertEquals("Wait for the backup operation to finish.",
            restoreBlockReason(canRestore = true, busy = true))
        assertEquals("Wait for the backup operation to finish.",
            restoreBlockReason(canRestore = false, busy = true))
    }

    @Test fun BK_05a_progress_and_retry_keep_counts_and_older_point_warning() {
        val counts = BackupCounts(12, 3, 2, 1, 4)
        val inspected = BackupUiState(counts = counts, olderDrivePoint = true)
        val started = inspected.restoring()
        assertTrue(started.busy)
        assertEquals("Restoring backup…", started.progress)
        assertEquals(counts, started.counts)
        assertTrue(started.olderDrivePoint)
        val failure = started.retryableFailure("Try again")
        assertFalse(failure.busy)
        assertTrue(failure.failed)
        assertEquals(counts, failure.counts)
        assertTrue(failure.olderDrivePoint)
        assertEquals("Try again", failure.message)
        val retry = failure.restoring()
        assertTrue(retry.busy)
        assertFalse(retry.failed)
        assertNull(retry.message)
    }
}
