package com.piyushdoorwar.ahaarly.data.drive

import java.io.Closeable
import java.io.File
import java.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Capture is consistent at [through]; files are staged so retention cannot remove them mid-upload. */
internal data class SyncCapture(
    val through: Long, val rows: List<SyncRow>, val photos: Map<String, File>, val staging: File,
) : Closeable {
    override fun close() { staging.deleteRecursively() }
}

internal interface SyncSource {
    suspend fun capture(full: Boolean): SyncCapture
    /** Advance the local logical clock and remove only changes covered by a committed head. */
    suspend fun acknowledge(through: Long)
}

internal interface SyncObjectStore {
    suspend fun head(name: String): String?
    /** Photos and published snapshots are immutable; an unpublished segment can be replaced. */
    suspend fun put(name: String, file: File, mime: String, replace: Boolean)
    suspend fun putWithProgress(name: String, file: File, mime: String, replace: Boolean, onCovered: (Long) -> Unit) {
        put(name, file, mime, replace)
        onCovered(file.length())
    }
}

/** DS-08: the head is the commit marker, never a partially uploaded segment. */
internal class IncrementalUploader(
    private val source: SyncSource, private val store: SyncObjectStore,
    private val device: String, private val label: String, private val appVersion: String,
    private val now: () -> String = { Instant.now().toString() },
    private val checkActive: suspend () -> Unit = {},
    private val onProgress: (BackupTransferProgress) -> Unit = {},
) {
    private val mutex = Mutex()

    suspend fun upload(): SyncHead? = mutex.withLock {
        val previous = store.head(SyncNames.head(device))?.let {
            syncJson.decodeFromString<SyncHead>(it).also { head -> head.validate(device) }
        }
        // Covers a successful head write followed by process death or a lost response.
        checkActive()
        if (previous != null) source.acknowledge(previous.through)
        source.capture(full = previous == null).use { batch ->
            if (previous != null && batch.rows.isEmpty()) return@withLock null
            check(previous == null || batch.through > previous.through)
            val number = previous?.let { Math.addExact(it.segment, 1) } ?: 0L
            // Serialize the staged payload before transfer so the denominator is real.
            val payload = File(batch.staging, "payload.json")
            val payloadName = if (previous == null) {
                val snapshot = SyncSnapshot(device, number, batch.through, batch.rows)
                snapshot.validate(device)
                payload.writeText(syncJson.encodeToString(snapshot))
                SyncNames.snapshot(device, number)
            } else {
                val segment = SyncSegment(device, number, batch.through, batch.rows)
                segment.validate(device)
                payload.writeText(syncJson.encodeToString(segment))
                SyncNames.segment(device, number)
            }
            val total = batch.photos.values.sumOf { it.length() } + payload.length()
            val progress = BackupCoverage(total, onProgress)
            batch.photos.toSortedMap().forEach { (hash, file) ->
                check(file.sha256() == hash)
                progress.cover(file.length()) { report ->
                    store.putWithProgress(SyncNames.photo(hash), file, "image/jpeg", replace = false, onCovered = report)
                }
            }
            progress.cover(payload.length()) { report ->
                store.putWithProgress(payloadName, payload, "application/json", replace = true, onCovered = report)
            }
            progress.finalizing()
            val next = SyncHead(device, number, previous?.snapshot ?: number, batch.through,
                label, appVersion, now(), restorePoints = previous?.restorePoints ?: listOf(number))
            next.validate(device)
            payload.writeText(syncJson.encodeToString(next))
            store.put(SyncNames.head(device), payload, "application/json", replace = true)
            checkActive()
            source.acknowledge(next.through)
            next
        }
    }

    /** Daily compaction also notices expired photo references, without changing local chat history. */
    suspend fun compact(readRows: suspend (SyncHead) -> List<SyncRow>): SyncHead? = mutex.withLock {
        val previous = store.head(SyncNames.head(device))?.let {
            syncJson.decodeFromString<SyncHead>(it).also { head -> head.validate(device) }
        } ?: return@withLock null
        checkActive()
        source.acknowledge(previous.through)
        val remote = readRows(previous)
        source.capture(full = true).use { batch ->
            val delta = snapshotDelta(remote, batch.rows, batch.through)
            if (delta.isEmpty() && previous.snapshot == previous.segment) return@withLock null
            val number = if (delta.isEmpty()) previous.segment else Math.addExact(previous.segment, 1)
            val through = if (delta.isEmpty()) previous.through else batch.through
            if (delta.isNotEmpty()) check(through > previous.through)
            batch.photos.toSortedMap().forEach { (hash, file) ->
                check(file.sha256() == hash)
                store.put(SyncNames.photo(hash), file, "image/jpeg", replace = false)
            }
            val payload = File(batch.staging, "payload.json")
            if (delta.isNotEmpty()) {
                val segment = SyncSegment(device, number, through, delta)
                segment.validate(device)
                payload.writeText(syncJson.encodeToString(segment))
                store.put(SyncNames.segment(device, number), payload, "application/json", replace = true)
            }
            val rows = batch.rows.map { it.copy(changedAt = minOf(it.changedAt, through)) }
            val snapshot = SyncSnapshot(device, number, through, rows)
            snapshot.validate(device)
            payload.writeText(syncJson.encodeToString(snapshot))
            store.put(SyncNames.snapshot(device, number), payload, "application/json", replace = true)
            val next = SyncHead(device, number, number, through, label, appVersion, now(),
                restorePoints = (listOf(number) + previous.restorePoints).distinct().sortedDescending().take(5))
            next.validate(device)
            payload.writeText(syncJson.encodeToString(next))
            store.put(SyncNames.head(device), payload, "application/json", replace = true)
            checkActive()
            source.acknowledge(through)
            next
        }
    }
}

internal fun snapshotDelta(before: List<SyncRow>, after: List<SyncRow>, time: Long): List<SyncRow> {
    val old = before.associateBy { it.table to it.id }
    val current = after.associateBy { it.table to it.id }
    fun comparable(row: SyncRow?) = row?.row?.let {
        if (row.table == "food_entry") kotlinx.serialization.json.JsonObject(it - "updated_at") else it
    }
    return after.filter { comparable(it) != comparable(old[it.table to it.id]) }
        .map { it.copy(changedAt = time) } +
        before.filter { (it.table to it.id) !in current }.map { SyncRow(it.table, it.id, time) }
}
