package com.piyushdoorwar.ahaarly.data.drive

import java.io.File
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** DS-24: exercise the production transport adapter, reader and maintenance against a fake Drive.
 * This does not exercise real OAuth, HTTP, WorkManager, Room or Health Connect.
 */
class DriveIntegrationTest {
    @get:Rule val temp = TemporaryFolder()
    private val device = "d165bcef-9f14-4b86-93e4-14194aa8c95c"
    private val first = Instant.parse("2026-11-01T00:00:00Z")
    private val today = Instant.parse("2026-12-11T00:00:00Z")

    private inner class MemoryDrive : DriveSyncFiles {
        val objects = linkedMapOf<String, Pair<DriveBackupFile, ByteArray>>()
        val legacy = mutableListOf<DriveBackupFile>()
        val deletes = mutableListOf<String>()
        var failName: String? = null
        var afterWrite: ((String) -> Unit)? = null
        override fun backups() = legacy.toList()
        override fun syncObjects() = objects.values.map { it.first }
        override fun syncObject(name: String) = objects[name]?.first
        override suspend fun uploadSync(name: String, file: File, fingerprint: String, mime: String,
            device: String, existing: DriveBackupFile?): DriveBackupFile {
            if (name == failName) throw IOException("fixture interruption")
            val metadata = DriveBackupFile(existing?.id ?: name, name, first.toString(), file.length().toString(),
                mapOf("format" to SYNC_FORMAT, "version" to SYNC_VERSION.toString(), "device" to device, "fingerprint" to fingerprint))
            objects[name] = metadata to file.readBytes()
            afterWrite?.invoke(name)
            return metadata
        }
        override suspend fun download(file: DriveBackupFile, destination: File, maxBytes: Long) {
            val bytes = objects[file.name]?.second ?: throw IOException("fixture missing")
            require(bytes.size <= maxBytes)
            destination.writeBytes(bytes)
        }
        override fun delete(id: String) {
            deletes += id
            objects.entries.removeAll { it.value.first.id == id }
            legacy.removeAll { it.id == id }
        }
    }
    private inner class Source : SyncSource {
        var clock = 10L
        val live = linkedMapOf<String, SyncRow>()
        val pending = linkedMapOf<String, SyncRow>()
        fun put(id: String) {
            val row = SyncRow("conversation", id, ++clock, buildJsonObject {
                put("id", id); put("daily_date", kotlinx.serialization.json.JsonNull)
                put("title", "fixture"); put("created_at", 1L); put("last_used_at", 1L)
            })
            live[id] = row; pending[id] = row
        }
        fun remove(id: String) {
            live.remove(id)
            pending[id] = SyncRow("conversation", id, ++clock)
        }
        override suspend fun capture(full: Boolean): SyncCapture {
            val stage = temp.newFolder()
            if (full) clock++
            return SyncCapture(clock, (if (full) live else pending).values.toList(), emptyMap(), stage)
        }
        override suspend fun acknowledge(through: Long) {
            clock = maxOf(clock, through)
            pending.entries.removeAll { it.value.changedAt <= through }
        }
    }

    @Test fun DS_24_interrupted_upload_rebuild_delete_and_historical_restore() = runBlocking {
        val drive = MemoryDrive()
        val source = Source()
        val cache = temp.newFolder()
        val store = DriveSyncObjectStore(drive, device, cache) {}
        val reader = DriveSyncReader(drive, cache) {}
        val engine = IncrementalUploader(source, store, device, "Test", "test", { today.toString() })
        source.put("keep"); source.put("delete")
        val initial = engine.upload()!!
        assertEquals(0L, initial.segment)
        source.remove("delete")
        drive.failName = SyncNames.head(device)
        try { engine.upload(); fail("Expected interruption") } catch (_: IOException) {}
        assertEquals(1, source.pending.size)
        assertEquals(setOf("keep", "delete"), reader.rowsForHead(initial).map { it.id }.toSet())
        drive.failName = null
        val next = engine.upload()!!
        assertEquals(1L, next.segment)
        assertTrue(source.pending.isEmpty())
        assertEquals(listOf("keep"), reader.rowsForHead(next).map { it.id })
        val latest = reader.list().first { it.kind == RestoreKind.LATEST }
        val (restored, _) = reader.rebuild(latest, temp.newFolder())
        assertEquals(listOf("keep"), restored.conversations.map { it.id })
        val older = reader.list().first { it.kind == RestoreKind.SNAPSHOT }
        val (historical, _) = reader.rebuild(older, temp.newFolder())
        assertEquals(setOf("keep", "delete"), historical.conversations.map { it.id }.toSet())
        val segment = drive.objects.remove(SyncNames.segment(device, 1))!!
        try { reader.rowsForHead(next); fail("Missing segment accepted") } catch (_: InvalidSyncFile) {}
        drive.objects[segment.first.name] = segment.first to byteArrayOf(1, 2, 3)
        try { reader.rowsForHead(next); fail("Corrupt segment accepted") } catch (_: InvalidSyncFile) {}
    }

    @Test fun DS_24_compaction_keeps_five_points_and_deletes_legacy_only_after_thirty_days() = runBlocking {
        val drive = MemoryDrive()
        val source = Source()
        val cache = temp.newFolder()
        val reader = DriveSyncReader(drive, cache) {}
        val store = DriveSyncObjectStore(drive, device, cache) {}
        val engine = IncrementalUploader(source, store, device, "Test", "test", { today.toString() })
        val maintenance = DriveSyncMaintenance(drive, reader, source) {}
        drive.legacy += DriveBackupFile("legacy", "ahaarly-backup-fixture.json")
        source.put("a")
        var head = engine.upload()!!
        repeat(6) {
            source.put("row-$it")
            engine.upload()
            head = engine.compact(reader::rowsForHead)!!
            maintenance.clean(head, first, first.plusSeconds(29 * 86400L))
        }
        assertEquals(5, reader.list().count { it.kind == RestoreKind.SNAPSHOT })
        assertEquals(1, reader.list().count { it.kind == RestoreKind.LEGACY })
        assertFalse(drive.objects.keys.any { it.startsWith("seg-") })
        assertEquals(source.live.keys, reader.rowsForHead(head).map { it.id }.toSet())
        maintenance.clean(head, first, today)
        assertTrue(drive.legacy.isEmpty())
        assertTrue("legacy" in drive.deletes)
    }

    @Test fun DS_24_account_switch_during_read_refuses_restore() = runBlocking {
        val drive = MemoryDrive()
        val cache = temp.newFolder()
        val source = Source()
        source.put("a")
        val engine = IncrementalUploader(source, DriveSyncObjectStore(drive, device, cache) {}, device,
            "Test", "test", { today.toString() })
        engine.upload()
        var checks = 0
        val reader = DriveSyncReader(drive, cache) { if (++checks > 1) throw DriveFailure.ACCESS }
        try { reader.list(); fail("Account switch accepted") } catch (_: DriveFailure) {}
    }
}
