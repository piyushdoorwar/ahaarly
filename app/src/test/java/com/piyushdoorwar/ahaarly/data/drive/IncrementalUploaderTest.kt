package com.piyushdoorwar.ahaarly.data.drive

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class IncrementalUploaderTest {
    @get:Rule val temp = TemporaryFolder()
    private val device = "d165bcef-9f14-4b86-93e4-14194aa8c95c"
    private fun row(time: Long) = SyncRow("message", "a", time, buildJsonObject { put("text", "fixture") })
    private inner class Source : SyncSource {
        var time = 10L
        var pending = true
        val acknowledgements = mutableListOf<Long>()
        override suspend fun capture(full: Boolean): SyncCapture {
            val stage = temp.newFolder()
            val photo = File(stage, "photo").apply { writeText("fixture") }
            return SyncCapture(time, if (full || pending) listOf(row(time)) else emptyList(),
                mapOf(photo.sha256() to photo), stage)
        }
        override suspend fun acknowledge(through: Long) {
            acknowledgements += through
            if (through >= time) pending = false
        }
    }
    private class Store : SyncObjectStore {
        val files = mutableMapOf<String, String>()
        val writes = mutableListOf<String>()
        var failHead = false
        var loseHeadResponse = false
        var beforeHeadWrite: (() -> Unit)? = null
        override suspend fun head(name: String) = files[name]
        override suspend fun put(name: String, file: File, mime: String, replace: Boolean) {
            if (!replace && name in files) return
            if (name.startsWith("head-")) beforeHeadWrite?.invoke()
            if (name.startsWith("head-") && failHead) throw IOException("fixture")
            writes += name
            files[name] = file.readText()
            if (name.startsWith("head-") && loseHeadResponse) throw IOException("fixture")
        }
    }
    private fun uploader(source: Source, store: Store) =
        IncrementalUploader(source, store, device, "Phone", "test", { "2026-12-11T00:00:00Z" })

    @Test fun BK_24a_progress_covers_staged_bytes_and_waits_for_head() = runBlocking {
        val source = Source()
        val store = Store()
        val events = mutableListOf<BackupTransferProgress>()
        val engine = IncrementalUploader(source, store, device, "Phone", "test",
            { "2026-12-11T00:00:00Z" }, onProgress = { events += it })
        store.beforeHeadWrite = {
            assertEquals(BackupTransferPhase.FINALIZING, events.last().phase)
            assertEquals(99, events.last().percent)
            assertTrue(source.acknowledgements.isEmpty())
        }
        engine.upload()
        assertEquals(0, events.first().percent)
        val values = events.mapNotNull { it.percent }
        assertEquals(values.sorted(), values)
        assertTrue(values.all { it in 0..99 })
        assertEquals(listOf(10L), source.acknowledgements)
        events.clear()
        assertNull(engine.upload())
        assertTrue(events.isEmpty())
    }

    @Test fun DS_08_photos_then_snapshot_then_head_then_acknowledgement() = runBlocking {
        val source = Source()
        val store = Store()
        val result = uploader(source, store).upload()!!
        assertEquals(0L, result.segment)
        assertTrue(store.writes[0].startsWith("img-"))
        assertEquals(SyncNames.snapshot(device, 0), store.writes[1])
        assertEquals(SyncNames.head(device), store.writes[2])
        assertEquals(listOf(10L), source.acknowledgements)
        source.time = 11; source.pending = true
        assertEquals(1L, uploader(source, store).upload()!!.segment)
        assertEquals(1, store.writes.count { it.startsWith("img-") })
        assertEquals(SyncNames.segment(device, 1), store.writes[3])
    }

    @Test fun DS_08_interrupted_segment_reuses_number_and_keeps_pending() = runBlocking {
        val source = Source()
        val store = Store()
        uploader(source, store).upload()
        source.time = 11; source.pending = true; store.failHead = true
        try { uploader(source, store).upload(); fail("Expected failure") } catch (_: IOException) { }
        assertTrue(source.pending)
        assertTrue(11L !in source.acknowledgements)
        source.time = 12
        store.failHead = false
        val next = uploader(source, store).upload()!!
        assertEquals(1L, next.segment)
        assertEquals(12L, next.through)
        assertFalse(source.pending)
    }

    @Test fun DS_08_lost_head_response_does_not_publish_duplicate_segment() = runBlocking {
        val source = Source()
        val store = Store()
        uploader(source, store).upload()
        source.time = 11; source.pending = true; store.loseHeadResponse = true
        try { uploader(source, store).upload(); fail("Expected failure") } catch (_: IOException) { }
        assertTrue(source.pending)
        store.loseHeadResponse = false
        assertNull(uploader(source, store).upload())
        assertFalse(source.pending)
        assertEquals(1, store.writes.count { it.startsWith("seg-") })
    }

    @Test fun DS_08_changes_during_upload_are_not_acknowledged_by_the_old_head() = runBlocking {
        val source = Source()
        val store = Store()
        uploader(source, store).upload()
        source.time = 11; source.pending = true
        store.beforeHeadWrite = { source.time = 12; source.pending = true }
        assertEquals(11L, uploader(source, store).upload()!!.through)
        assertTrue(source.pending)
        store.beforeHeadWrite = null
        assertEquals(2L, uploader(source, store).upload()!!.segment)
        assertFalse(source.pending)
    }

    @Test fun DS_11_daily_snapshot_is_published_before_head_and_never_rewrites_a_committed_snapshot() = runBlocking {
        val source = Source()
        val store = Store()
        val uploader = uploader(source, store)
        uploader.upload()
        source.time = 11; source.pending = true
        uploader.upload()
        source.time = 12
        val compacted = uploader.compact { listOf(row(11)) }!!
        assertEquals(1L, compacted.segment)
        assertEquals(1L, compacted.snapshot)
        assertEquals(listOf(1L, 0L), compacted.restorePoints)
        assertEquals(11L, compacted.through)
        assertEquals(SyncNames.snapshot(device,1),store.writes[store.writes.lastIndex-1])
        assertEquals(SyncNames.head(device),store.writes.last())
        val writes = store.writes.toList()
        assertNull(uploader.compact { listOf(row(11)) })
        assertEquals(writes, store.writes)
    }

    @Test fun DS_08_account_change_after_head_does_not_clear_outbox() = runBlocking {
        val source = Source()
        val store = Store()
        var active = true
        store.beforeHeadWrite = { active = false }
        val engine = IncrementalUploader(source, store, device, "Phone", "test",
            { "2026-12-11T00:00:00Z" }, checkActive = { if (!active) throw DriveFailure.ACCESS })
        try { engine.upload(); fail("Expected account guard") } catch (_: DriveFailure) { }
        assertTrue(source.pending)
        assertTrue(source.acknowledgements.isEmpty())
        active = true
        store.beforeHeadWrite = null
        assertNull(engine.upload())
        assertFalse(source.pending)
    }

    @Test fun DS_15_restore_preview_is_bound_to_original_account() {
        assertTrue(restoreOwnerMatches("first", "first"))
        assertFalse(restoreOwnerMatches("first", "second"))
        assertFalse(restoreOwnerMatches("first", null))
        assertTrue(restoreOwnerMatches(null, "second"))
    }

    @Test fun DS_06_missing_format_or_version_is_rejected() {
        val text = """{"device":"$device","segment":0,"snapshot":0,"through":0,"label":"Phone","appVersion":"test","writtenAt":"now"}"""
        try { syncJson.decodeFromString<SyncHead>(text); fail("Missing format and version") }
        catch (_: kotlinx.serialization.SerializationException) { }
    }

    @Test fun DS_06_newer_version_is_rejected() {
        val head = SyncHead(device, 1, 0, 10, "Phone", "test", "now", version = 2)
        try { head.validate(device); fail("Expected version refusal") }
        catch (e: InvalidSyncFile) { assertTrue(e.message!!.contains("newer")) }
    }
}
