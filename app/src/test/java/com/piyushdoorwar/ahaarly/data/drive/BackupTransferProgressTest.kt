package com.piyushdoorwar.ahaarly.data.drive

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BackupTransferProgressTest {
    @Test fun BK_24a_offsets_and_reuse_do_not_double_count_or_complete_early() = runBlocking {
        val events = mutableListOf<BackupTransferProgress>()
        val tracker = BackupCoverage(1000) { events += it }
        tracker.cover(800) { report ->
            report(300); report(200); report(300); report(800)
        }
        tracker.cover(200) { it(200) }
        tracker.finalizing()
        assertEquals(listOf(0, 30, 30, 30, 80, 99, 99), events.map { it.percent })
        assertEquals(1000L, events.last().coveredBytes)
        assertEquals(BackupTransferPhase.FINALIZING, events.last().phase)
    }

    @Test fun BK_24a_unknown_work_has_no_percentage() {
        assertNull(BackupTransferProgress(BackupTransferPhase.PREPARING).percent)
        assertNull(BackupTransferProgress(BackupTransferPhase.MAINTENANCE).percent)
    }
}
