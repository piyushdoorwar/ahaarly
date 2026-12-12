package com.piyushdoorwar.ahaarly.data.drive

import java.io.File
import java.nio.file.Files

/** DS-05: only hidden appDataFolder objects tagged as incremental sync are visible here. */
internal class DriveSyncObjectStore(
    private val files: DriveSyncFiles, private val device: String, private val cache: File,
    private val checkAccount: suspend () -> Unit,
) : SyncObjectStore {
    var uploadedBytes: Long = 0
        private set

    override suspend fun head(name: String): String? {
        require(name == SyncNames.head(device))
        checkAccount()
        val existing = files.syncObject(name) ?: return null
        if (existing.bytes !in 1..(64 * 1024L) ||
            existing.appProperties["format"] != SYNC_FORMAT ||
            existing.appProperties["device"] != device)
            throw InvalidSyncFile("Invalid backup head.")
        val version = existing.appProperties["version"]?.toIntOrNull()
        if (version != null && version > SYNC_VERSION) throw InvalidSyncFile("This backup needs a newer version of Ahaarly.")
        if (version != SYNC_VERSION) throw InvalidSyncFile("Invalid backup head.")
        val local = Files.createTempFile(cache.toPath(), "sync-head-", ".json").toFile()
        try {
            files.download(existing, local, maxBytes = existing.bytes)
            checkAccount()
            if (local.length() != existing.bytes || local.sha256() != existing.fingerprint)
                throw InvalidSyncFile("Invalid backup head.")
            return local.readText()
        } finally {
            local.delete()
        }
    }

    override suspend fun put(name: String, file: File, mime: String, replace: Boolean) =
        putWithProgress(name, file, mime, replace) {}

    override suspend fun putWithProgress(name: String, file: File, mime: String, replace: Boolean, onCovered: (Long) -> Unit) {
        val photo = mime == "image/jpeg"
        val fingerprint = file.sha256()
        if (photo) {
            require(name == SyncNames.photo(fingerprint) && !replace)
        } else {
            require(mime == "application/json" && replace)
            require(name == SyncNames.head(device) ||
                name.matches(Regex("(seg|snap)-$device-[0-9]+[.]json")))
        }
        checkAccount()
        val existing = files.syncObject(name)
        if (existing != null) {
            if (existing.fingerprint == fingerprint && existing.bytes == file.length()) {
                checkAccount()
                onCovered(file.length())
                return
            }
            if (!replace) throw InvalidSyncFile("A backup photo does not match its hash.")
        }
        val uploaded = files.uploadSync(name, file, fingerprint, mime, device, existing, onCovered)
        checkAccount()
        if (uploaded.name != name || uploaded.fingerprint != fingerprint || uploaded.bytes != file.length())
            throw DriveFailure.UNAVAILABLE
        uploadedBytes += file.length()
        onCovered(file.length())
    }
}
