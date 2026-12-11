package com.piyushdoorwar.ahaarly.data.drive

import java.time.Duration
import java.time.Instant

internal fun snapshotsToKeep(numbers: List<Long>, newest: Long): Set<Long> =
    numbers.filter { it <= newest }.distinct().sortedDescending().take(5).toSet()

internal fun legacyCleanupDue(firstSnapshot: Instant?, now: Instant): Boolean =
    firstSnapshot != null && Duration.between(firstSnapshot, now) >= Duration.ofDays(30)

internal fun unreferencedPhotos(files: List<DriveBackupFile>, referenced: Set<String>, now: Instant): List<DriveBackupFile> =
    files.filter { file ->
        val hash = file.name.removePrefix("img-").removeSuffix(".jpg")
        file.name == "img-$hash.jpg" && hash.matches(Regex("[0-9a-f]{64}")) &&
            hash !in referenced && file.createdTime != null &&
            Duration.between(file.created, now) >= Duration.ofDays(1)
    }

/** Mark before sweep. If any retained object cannot be verified, do not delete photos. */
internal class DriveSyncMaintenance(
    private val drive: DriveSyncFiles, private val reader: DriveSyncReader,
    private val source: SyncSource, private val checkAccount: suspend () -> Unit,
) {
    suspend fun clean(head: SyncHead, firstSnapshot: Instant?, now: Instant = Instant.now()) {
        checkAccount()
        val inventory = drive.syncObjects()
        // Only compact the current device's committed history, never another device's files.
        val snapshotFiles = inventory.filter { snapshotNumber(it.name, head.device) != null }
        val keep = head.restorePoints.toSet()
        if (!snapshotFiles.mapNotNull { snapshotNumber(it.name, head.device) }.containsAll(keep))
            throw InvalidSyncFile("Backup snapshot missing.")
        reader.rowsForHead(head) // verify the committed chain before pruning anything
        val expired = snapshotFiles.filter {
            val n = snapshotNumber(it.name, head.device)!!
            n <= head.snapshot && n !in keep
        } + inventory.filter { (segmentNumber(it.name, head.device) ?: Long.MAX_VALUE) <= head.snapshot }
        val expiredIds = expired.map { it.id }.toSet()
        val retained = inventory.filterNot { it.id in expiredIds }
        val hashes = mutableSetOf<String>()
        val heads = retained.filter { it.name.startsWith("head-") }.associate { file ->
            val device = file.name.removePrefix("head-").removeSuffix(".json")
            device to reader.readHead(file, device)
        }
        if (heads[head.device] != head) throw InvalidSyncFile("Backup head changed.")
        // Verify other heads too, then mark *all* remaining snapshots and segments, including unpublished ones.
        heads.values.forEach { hashes += photoReferences(reader.rowsForHead(it)) }
        for (file in retained) {
            val device = file.appProperties["device"] ?: continue
            when {
                snapshotNumber(file.name, device) != null -> hashes += photoReferences(reader.readSnapshot(file, device).rows)
                segmentNumber(file.name, device) != null -> hashes += photoReferences(reader.readSegment(file, device).changes)
            }
        }
        source.capture(full = true).use { hashes += photoReferences(it.rows) }
        checkAccount()
        // Concurrent changes to the remote inventory abort cleanup. Phase 2 will need a cross-device GC protocol.
        if (drive.syncObjects().map { it.id to it.fingerprint }.toSet() != inventory.map { it.id to it.fingerprint }.toSet()) return
        expired.forEach { checkAccount(); drive.delete(it.id) }
        // Shared-photo GC only runs on a single active history; preserve photos conservatively
        // when other device histories are present, since phase 2 is not approved.
        if (heads.size == 1) unreferencedPhotos(retained, hashes, now).forEach { checkAccount(); drive.delete(it.id) }
        if (legacyCleanupDue(firstSnapshot, now)) drive.backups().forEach { checkAccount(); drive.delete(it.id) }
    }
}

/** DS-18: only hidden backup objects; remove heads first and never touch local rows/outbox. */
internal suspend fun deleteDriveBackupObjects(drive: DriveSyncFiles, checkAccount: suspend () -> Unit) {
    checkAccount()
    val all = drive.syncObjects().sortedBy { if (it.name.startsWith("head-")) 0 else 1 } + drive.backups()
    all.distinctBy { it.id }.forEach {
        checkAccount()
        drive.delete(it.id)
    }
    checkAccount()
}
