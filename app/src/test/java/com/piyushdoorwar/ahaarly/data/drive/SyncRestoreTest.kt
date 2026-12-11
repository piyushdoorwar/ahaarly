package com.piyushdoorwar.ahaarly.data.drive

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import org.junit.Assert.*
import org.junit.Test

class SyncRestoreTest {
    private val device = "d165bcef-9f14-4b86-93e4-14194aa8c95c"
    private fun record(id: String, time: Long) = SyncRow("message", id, time, buildJsonObject { put("id", id) })
    @Test fun DS_14_rebuild_preserves_updates_inserts_and_deletes() {
        val base = SyncSnapshot(device, 0, 10, listOf(record("a", 10), record("b", 10)))
        val changes = listOf(SyncSegment(device, 1, 11, listOf(SyncRow("message", "a", 11))),
            SyncSegment(device, 2, 12, listOf(record("b", 12), record("c", 12))))
        val head = SyncHead(device, 2, 0, 12, "Phone", "test", "2026-12-11T00:00:00Z")
        assertEquals(listOf(record("b", 12), record("c", 12)), rebuildSyncRows(base, changes, head))
        assertEquals(setOf("a", "b"), base.rows.map { it.id }.toSet())
        try { rebuildSyncRows(base, changes.drop(1), head); fail("Missing segment accepted") }
        catch (_: InvalidSyncFile) { }
    }
    @Test fun DS_12_only_five_committed_snapshots_are_kept() {
        assertEquals(setOf(6L,5L,4L,3L,2L), snapshotsToKeep((0L..7L).toList(),6L))
    }

    @Test fun DS_17_legacy_backups_are_retained_until_thirty_days() {
        val first = java.time.Instant.parse("2026-11-11T00:00:00Z")
        assertFalse(legacyCleanupDue(first, first.plusSeconds(30*86400L-1)))
        assertTrue(legacyCleanupDue(first, first.plusSeconds(30*86400L)))
        assertFalse(legacyCleanupDue(null, first))
    }

    @Test fun DS_11_retention_only_photo_change_creates_delta() {
        val a = "a".repeat(64)
        val before = SyncRow("message", "m", 1, buildJsonObject { putJsonArray("image_hashes") { add(a) } })
        val after = SyncRow("message", "m", 2, buildJsonObject { putJsonArray("image_hashes") {} })
        assertEquals(listOf(after.copy(changedAt = 3)), snapshotDelta(listOf(before), listOf(after),3))
        assertTrue(snapshotDelta(listOf(before), listOf(before.copy(changedAt=2)),3).isEmpty())
        assertEquals(listOf(SyncRow("message","m",3)),snapshotDelta(listOf(before),emptyList(),3))
    }

    @Test fun DS_13_photo_references_include_profile_and_messages_but_not_tombstones() {
        val a = "a".repeat(64)
        val b = "b".repeat(64)
        val rows = listOf(SyncRow("message", "m", 1, buildJsonObject { putJsonArray("image_hashes") { add(a) } }),
            SyncRow("settings", "profile", 2, buildJsonObject { put("photo_hash", b) }),
            SyncRow("message", "deleted", 3))
        assertEquals(setOf(a, b), photoReferences(rows))
    }
}
