package com.piyushdoorwar.ahaarly.data.drive

import com.piyushdoorwar.ahaarly.data.backup.BackupSnapshot
import java.io.File
import java.nio.file.Files

internal enum class RestoreKind { LATEST, SNAPSHOT, LEGACY }

internal data class DriveRestorePoint(
    val file: DriveBackupFile, val kind: RestoreKind, val device: String? = null,
    val number: Long? = null, val label: String? = null,
    val date: java.time.Instant = file.created,
) {
    val older get() = kind != RestoreKind.LATEST
}

internal class DriveSyncReader(
    private val drive: DriveSyncFiles, private val cache: File,
    private val checkAccount: suspend () -> Unit,
) {
    suspend fun list(): List<DriveRestorePoint> {
        checkAccount()
        val objects = drive.syncObjects()
        val heads = objects.filter { it.name.startsWith("head-") }.map { file ->
            val device = file.name.removePrefix("head-").removeSuffix(".json")
            val head = readHead(file, device)
            DriveRestorePoint(file, RestoreKind.LATEST, device, head.segment, head.label, java.time.Instant.parse(head.writtenAt)) to head
        }.sortedByDescending { java.time.Instant.parse(it.second.writtenAt) }
        val latest = heads.map { it.first }
        val snapshots = heads.flatMap { (_, head) ->
            objects.mapNotNull { file ->
                val n = snapshotNumber(file.name, head.device) ?: return@mapNotNull null
                if (n !in head.restorePoints) return@mapNotNull null
                DriveRestorePoint(file, RestoreKind.SNAPSHOT, head.device, n, head.label)
            }
        }.sortedByDescending { it.file.created }
        val legacy = drive.backups().map { DriveRestorePoint(it, RestoreKind.LEGACY) }
        checkAccount()
        return latest + snapshots + legacy
    }

    suspend fun readHead(file: DriveBackupFile, device: String): SyncHead =
        syncJson.decodeFromString<SyncHead>(readText(file, 64 * 1024L)).also { it.validate(device) }

    suspend fun readSnapshot(file: DriveBackupFile, device: String): SyncSnapshot =
        syncJson.decodeFromString<SyncSnapshot>(readText(file)).also {
            it.validate(device)
            if (file.name != SyncNames.snapshot(device, it.number)) throw InvalidSyncFile("Invalid backup snapshot.")
        }

    suspend fun readSegment(file: DriveBackupFile, device: String): SyncSegment =
        syncJson.decodeFromString<SyncSegment>(readText(file)).also {
            it.validate(device)
            if (file.name != SyncNames.segment(device, it.number)) throw InvalidSyncFile("Invalid backup segment.")
        }

    suspend fun rebuild(point: DriveRestorePoint, staging: File): Pair<BackupSnapshot, Long> {
        val device = point.device ?: throw InvalidSyncFile("Invalid backup device.")
        val rows: List<SyncRow>
        val through: Long
        if (point.kind == RestoreKind.LATEST) {
            val head = readHead(required(SyncNames.head(device)), device)
            rows = rowsForHead(head)
            through = head.through
        } else {
            val n = point.number ?: throw InvalidSyncFile("Invalid backup snapshot.")
            val head = readHead(required(SyncNames.head(device)), device)
            if (n !in head.restorePoints) throw InvalidSyncFile("This restore point is no longer available.")
            val snapshot = readSnapshot(required(SyncNames.snapshot(device, n)), device)
            rows = snapshot.rows
            through = snapshot.through
        }
        val photos = linkedMapOf<String, File>()
        for (hash in photoReferences(rows)) {
            val file = required(SyncNames.photo(hash))
            val local = File(staging, SyncNames.photo(hash))
            downloadVerified(file, local, 8 * 1024 * 1024L)
            if (local.sha256() != hash) throw InvalidSyncFile("A backup photo is invalid.")
            photos[hash] = local
        }
        return decodeSyncLibrary(rows, photos) to through
    }

    suspend fun rowsForHead(head: SyncHead): List<SyncRow> {
        val device = head.device
        val snapshot = readSnapshot(required(SyncNames.snapshot(device, head.snapshot)), device)
        if (head.segment - head.snapshot > 100_000) throw InvalidSyncFile("Too many backup segments.")
        val segments = mutableListOf<SyncSegment>()
        for (n in head.snapshot + 1..head.segment)
            segments += readSegment(required(SyncNames.segment(device, n)), device)
        return rebuildSyncRows(snapshot, segments, head)
    }

    private suspend fun required(name: String): DriveBackupFile {
        checkAccount()
        return drive.syncObject(name) ?: throw InvalidSyncFile("A backup file is missing.")
    }

    private suspend fun readText(file: DriveBackupFile, max: Long = 128 * 1024 * 1024L): String {
        val local = Files.createTempFile(cache.toPath(), "sync-read-", ".json").toFile()
        try {
            downloadVerified(file, local, max)
            return local.readText()
        } finally { local.delete() }
    }

    private suspend fun downloadVerified(file: DriveBackupFile, local: File, max: Long) {
        checkAccount()
        if (file.bytes !in 1..max || file.appProperties["format"] != SYNC_FORMAT)
            throw InvalidSyncFile("Invalid backup file.")
        val version = file.appProperties["version"]?.toIntOrNull()
        if (version != null && version > SYNC_VERSION) throw InvalidSyncFile("This backup needs a newer version of Ahaarly.")
        if (version != SYNC_VERSION) throw InvalidSyncFile("Invalid backup file.")
        drive.download(file, local, maxBytes = file.bytes)
        checkAccount()
        if (local.length() != file.bytes || local.sha256() != file.fingerprint)
            throw InvalidSyncFile("A backup file is incomplete or damaged.")
    }
}

internal fun snapshotNumber(name: String, device: String): Long? =
    name.takeIf { it.startsWith("snap-$device-") && it.endsWith(".json") }
        ?.removePrefix("snap-$device-")?.removeSuffix(".json")?.toLongOrNull()?.takeIf { it >= 0 }

internal fun segmentNumber(name: String, device: String): Long? =
    name.takeIf { it.startsWith("seg-$device-") && it.endsWith(".json") }
        ?.removePrefix("seg-$device-")?.removeSuffix(".json")?.toLongOrNull()?.takeIf { it > 0 }
