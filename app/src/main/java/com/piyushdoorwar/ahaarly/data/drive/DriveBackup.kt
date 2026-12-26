package com.piyushdoorwar.ahaarly.data.drive

import com.piyushdoorwar.ahaarly.core.storage.NotEnoughSpace
import com.piyushdoorwar.ahaarly.core.storage.StorageSpace
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.data.backup.BackupRepository
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import com.piyushdoorwar.ahaarly.data.telemetry.AppTelemetry
import java.io.IOException
import java.nio.file.Files
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import com.piyushdoorwar.ahaarly.data.backup.RestorePreviewExpired
import com.piyushdoorwar.ahaarly.data.backup.RestoreNeedsRecovery
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val REVOKE_FAILED = "Couldn't revoke Drive access. Try Disconnect again."

private val Context.drivePrefs by preferencesDataStore(
    name = "drive_backup",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

@Serializable
internal data class DriveStatus(
    val owner: String? = null,
    val email: String? = null,
    val lastTime: String? = null,
    val lastSize: Long = 0,
    val error: String? = null,
    val lastVerifiedAt: String? = null,
    val backupExpectedSince: String? = null,
    /** DS-05: belongs to this Drive connection, never the exported library. */
    val deviceId: String? = null,
    val initialSnapshotComplete: Boolean = false,
    val firstSnapshotAt: String? = null,
) {
    val automaticBlocked get() = driveAutomaticBlocked(error)

    /** BK-14: a matching existing backup is verified without uploading a duplicate. */
    fun overdueSince(now: Instant): Instant? {
        if (owner == null || error != null || initialSnapshotComplete) return null
        val anchor = listOfNotNull(lastVerifiedAt, lastTime, backupExpectedSince)
            .mapNotNull { runCatching { Instant.parse(it) }.getOrNull() }.maxOrNull() ?: return null
        return anchor.takeIf { Duration.between(it, now) >= Duration.ofDays(3) }
    }
}

internal class DriveBackup(
    private val context: Context,
    private val backup: BackupRepository,
    private val settings: SettingsStore,
    private val syncSource: SyncSource,
    private val appVersion: String,
    private val telemetry: AppTelemetry? = null,
) {
    val authorization = DriveAuthorization(context)
    private val operation = Mutex()
    private val _uploading = MutableStateFlow(false)
    val uploading = _uploading.asStateFlow()
    private val _transferProgress = MutableStateFlow<BackupTransferProgress?>(null)
    val transferProgress = _transferProgress.asStateFlow()
    val status = context.drivePrefs.data.map { prefs ->
        prefs[STATUS]?.let { Json.decodeFromString<DriveStatus>(it) } ?: DriveStatus()
    }
    val restoreOffered = context.drivePrefs.data.map { it[RESTORE_OFFERED] == "yes" }

    suspend fun dismissRestoreOffer() {
        context.drivePrefs.edit { it[RESTORE_OFFERED] = "yes" }
        if (INCREMENTAL_BACKUP_ENABLED) {
            val current = status.first()
            if (current.owner != null && !current.automaticBlocked &&
                settings.values.first().account?.id == current.owner)
                enqueueIncrementalTrigger(context, immediate = true, unmetered = !current.initialSnapshotComplete)
        }
    }

    suspend fun connect(account: SignedInAccount, accessToken: String) = locked {
        requireAccount(account)
        DriveFiles(accessToken).backups()
        requireAccount(account)
        val previous = status.first()
        val now = Instant.now().toString()
        save(if (previous.owner == account.id) previous.copy(email = account.email, error = null,
            backupExpectedSince = previous.backupExpectedSince ?: previous.lastTime ?: now,
            deviceId = previous.deviceId ?: java.util.UUID.randomUUID().toString())
            else DriveStatus(owner = account.id, email = account.email, backupExpectedSince = now,
                deviceId = java.util.UUID.randomUUID().toString()))
        ensureDailyWork()
    }

    suspend fun recordConnectedBackupSeen(account: SignedInAccount) = locked {
        val current = status.first()
        if (current.owner == account.id && current.error != REVOKE_FAILED &&
            current.backupExpectedSince == null && current.lastTime == null && current.lastVerifiedAt == null
        ) {
            requireAccount(account)
            save(current.copy(backupExpectedSince = Instant.now().toString()))
        }
    }

    suspend fun disconnect(account: SignedInAccount) = locked {
        val previous = status.first().takeIf { it.owner == account.id } ?: return@locked
        requireAccount(account)
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        cancelIncrementalWork(context)
        save(DriveStatus())
        try {
            authorization.revoke(account.email)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            save(previous.copy(error = REVOKE_FAILED))
            throw DriveFailure.UNAVAILABLE
        }
    }

    internal fun ensureDailyWork() {
        val request = PeriodicWorkRequestBuilder<DriveBackupWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(
                if (INCREMENTAL_BACKUP_ENABLED) NetworkType.CONNECTED else NetworkType.UNMETERED)
                .setRequiresBatteryNotLow(!INCREMENTAL_BACKUP_ENABLED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** True when a backup was published. Background work can skip an unavailable connection. */
    suspend fun backUp(automatic: Boolean = false, daily: Boolean = false): Boolean =
        if (INCREMENTAL_BACKUP_ENABLED) incrementalBackUp(automatic, daily) else fullBackUp(automatic)

    private suspend fun fullBackUp(automatic: Boolean): Boolean = locked {
        if (backup.hasPendingRestore()) throw DriveFailure.UNAVAILABLE
        val current = status.first()
        if (current.error == REVOKE_FAILED) {
            if (automatic) return@locked false
            throw DriveFailure.ACCESS
        }
        val account = settings.values.first().account?.takeIf { it.id == current.owner }
            ?: if (automatic) return@locked false else throw DriveFailure.ACCESS
        _transferProgress.value = BackupTransferProgress(BackupTransferPhase.PREPARING)
        _uploading.value = true
        try {
            val drive = files(account)
            val existing = drive.backups()
            val local = Files.createTempFile(context.cacheDir.toPath(), "drive-export-", ".json").toFile()
            try {
                val fingerprint = backup.export(local)
                requireAccount(account)
                currentCoroutineContext().ensureActive()
                val same = existing.firstOrNull()?.takeIf { it.fingerprint == fingerprint }
                val coverage = BackupCoverage(local.length()) { _transferProgress.value = it }
                val latest = if (same != null) {
                    coverage.cover(local.length()) { it(local.length()) }
                    same
                } else {
                    var uploaded: DriveBackupFile? = null
                    coverage.cover(local.length()) { report ->
                        uploaded = drive.upload(timeName(), local, fingerprint, report)
                        report(local.length())
                    }
                    requireNotNull(uploaded)
                }
                coverage.finalizing()
                save(current.copy(lastTime = latest.created.toString(), lastSize = latest.bytes.takeIf { it > 0 } ?: local.length(),
                    error = null, lastVerifiedAt = Instant.now().toString()))
                val remaining = if (same == null) drive.backups() else existing
                remaining.drop(5).forEach {
                    requireAccount(account)
                    drive.delete(it.id)
                }
                if (same == null) {
                    telemetry?.recordFeature("backup_completed", "backup", detail = "drive_auto")
                }
                same == null
            } finally {
                local.delete()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            telemetry?.recordError("drive_backup_error", "backup", e)
            save(status.first().copy(error = if (e is DriveFailure || e is NotEnoughSpace) e.message else "No connection. Try again."))
            throw e
        } catch (e: Exception) {
            telemetry?.recordError("drive_backup_error", "backup", e)
            save(status.first().copy(error = DriveFailure.UNAVAILABLE.message))
            throw DriveFailure.UNAVAILABLE
        } finally {
            _transferProgress.value = null
            _uploading.value = false
        }
    }

    /** DS-07/16/19..22: first snapshot requires unmetered data unless explicitly requested. */
    private suspend fun incrementalBackUp(automatic: Boolean, daily: Boolean): Boolean = locked {
        val current = status.first()
        val account = settings.values.first().account?.takeIf { it.id == current.owner }
            ?: if (automatic) return@locked false else throw DriveFailure.ACCESS
        if (current.error == REVOKE_FAILED || automatic && current.automaticBlocked) {
            if (automatic) return@locked false
            throw DriveFailure.ACCESS
        }
        if (backup.hasPendingRestore()) {
            if (automatic) return@locked false
            throw DriveFailure.UNAVAILABLE
        }
        if (automatic && !backup.hasLocalData() && !restoreOffered.first()) return@locked false
        if (!authorization.available()) {
            if (automatic) return@locked false
            throw DriveFailure.UNAVAILABLE
        }
        val network = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (initialSyncNeedsUnmetered(current.initialSnapshotComplete, automatic) && network.isActiveNetworkMetered) {
            enqueueIncrementalTrigger(context, immediate = true, unmetered = true)
            return@locked false
        }
        _transferProgress.value = BackupTransferProgress(BackupTransferPhase.PREPARING)
        _uploading.value = true
        try {
            val device = current.deviceId ?: java.util.UUID.randomUUID().toString().also {
                save(current.copy(deviceId = it))
            }
            val drive = files(account)
            if (daily || !current.initialSnapshotComplete) backup.requireSnapshotSpace(withPhotos = !current.initialSnapshotComplete)
            val store = DriveSyncObjectStore(drive, device, context.cacheDir) { requireAccount(account) }
            val reader = DriveSyncReader(drive, context.cacheDir) { requireAccount(account) }
            val uploader = IncrementalUploader(syncSource, store, device, Build.MODEL, appVersion,
                checkActive = { requireAccount(account) }, onProgress = { _transferProgress.value = it })
            val result = uploader.upload()
            if (result == null) _transferProgress.value = BackupTransferProgress(BackupTransferPhase.FINALIZING)
            val uploadedHead = result ?: store.head(SyncNames.head(device))?.let {
                syncJson.decodeFromString<SyncHead>(it).also { value -> value.validate(device) }
            } ?: throw DriveFailure.UNAVAILABLE
            val first = current.firstSnapshotAt ?: uploadedHead.writtenAt
            // The upload has committed. A later maintenance failure can be retried separately.
            recordVerifiedHead(account, uploadedHead, first, store.uploadedBytes.takeIf { result != null })
            if (daily) _transferProgress.value = BackupTransferProgress(BackupTransferPhase.MAINTENANCE)
            val compacted = if (daily) uploader.compact(reader::rowsForHead) else null
            val head = compacted ?: uploadedHead
            val changed = result != null || compacted != null
            if (compacted != null) recordVerifiedHead(account, compacted, first, store.uploadedBytes)
            if (daily) DriveSyncMaintenance(drive, reader, syncSource) { requireAccount(account) }
                .clean(head, Instant.parse(first))
            if (changed) try {
                telemetry?.recordFeature("backup_completed", "backup", detail = "drive_incremental")
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                // Diagnostics cannot invalidate an already committed backup.
            }
            changed
        } catch (e: CancellationException) {
            throw e
        } catch (e: DriveFailure) {
            telemetry?.recordError("drive_backup_error", "backup", errorCodeOverride = e.diagnosticCode)
            save(status.first().copy(error = e.message))
            throw e
        } catch (e: IOException) {
            telemetry?.recordError("drive_backup_error", "backup", e)
            save(status.first().copy(error = when {
                e is NotEnoughSpace -> e.message
                StorageSpace.isFull(e) -> "Not enough free space. Free some space, then try again."
                else -> "No connection. Try again."
            }))
            throw e
        } catch (e: InvalidSyncFile) {
            telemetry?.recordError("drive_backup_error", "backup", errorCodeOverride = "schema_invalid")
            save(status.first().copy(error = e.message))
            throw DriveFailure.UNAVAILABLE
        } catch (_: Exception) {
            // DS-21: never send exceptions which may contain serialized private rows.
            telemetry?.recordError("drive_backup_error", "backup", errorCodeOverride = "unexpected")
            save(status.first().copy(error = DriveFailure.UNAVAILABLE.message))
            throw DriveFailure.UNAVAILABLE
        } finally {
            _transferProgress.value = null
            _uploading.value = false
        }
    }

    private suspend fun recordVerifiedHead(account: SignedInAccount, head: SyncHead, first: String, uploadedBytes: Long?) {
        requireAccount(account)
        val previous = status.first()
        save(previous.copy(initialSnapshotComplete = true, firstSnapshotAt = first, lastTime = head.writtenAt,
            lastSize = uploadedBytes ?: previous.lastSize, error = null, lastVerifiedAt = Instant.now().toString()))
    }

    suspend fun list(account: SignedInAccount) = locked {
        DriveSyncReader(files(account), context.cacheDir) { requireAccount(account) }.list()
    }

    suspend fun inspect(account: SignedInAccount, point: DriveRestorePoint) = locked {
        StorageSpace.require(context.filesDir, point.file.bytes)
        val drive = files(account)
        if (point.kind == RestoreKind.LEGACY) {
            val local = Files.createTempFile(context.cacheDir.toPath(), "drive-import-", ".json").toFile()
            try {
                drive.download(point.file, local)
                requireAccount(account)
                backup.inspect(local).copy(syncThrough = 0L, driveOwner = account.id)
            } finally { local.delete() }
        } else {
            val staging = Files.createTempDirectory(context.cacheDir.toPath(), "sync-restore-").toFile()
            try {
                val (data, through) = DriveSyncReader(drive, context.cacheDir) { requireAccount(account) }
                    .rebuild(point, staging)
                requireAccount(account)
                backup.inspectIncremental(data, staging, through).copy(driveOwner = account.id)
            } catch (error: Throwable) {
                staging.deleteRecursively()
                throw error
            }
        }
    }

    /** A restored library starts a new history; never append to a head for a different state. */
    suspend fun restore(preview: com.piyushdoorwar.ahaarly.data.backup.BackupPreview): Boolean = locked {
        withContext(NonCancellable) {
            if (backup.hasPendingRestore()) throw RestoreNeedsRecovery()
            val current = status.first()
            val signedIn = settings.values.first().account
            if (!restoreOwnerMatches(preview.driveOwner, signedIn?.id))
                throw RestorePreviewExpired("The Google account changed. Select the backup again.")
            val account = signedIn?.takeIf { it.id == current.owner }
            if (account != null) {
                requireAccount(account)
                // Rotate before replacement so interruption cannot append restored data to the old history.
                save(current.copy(deviceId = java.util.UUID.randomUUID().toString(), initialSnapshotComplete = false, firstSnapshotAt = null,
                    lastTime = null, lastSize = 0, lastVerifiedAt = null, backupExpectedSince = Instant.now().toString()))
            }
            backup.restore(preview)
            // Data and settings have committed. Scheduling is not part of the destructive restore.
            runCatching { dismissRestoreOffer() }.isSuccess
        }
    }

    suspend fun deleteAll(account: SignedInAccount) = locked {
        val drive = files(account)
        deleteDriveBackupObjects(drive) { requireAccount(account) }
        // Delete while disconnected must not silently enable backup for a different account.
        val current = status.first()
        if (current.owner == account.id) save(current.copy(lastTime = null, lastSize = 0, error = null, lastVerifiedAt = null,
            deviceId = java.util.UUID.randomUUID().toString(), initialSnapshotComplete = false, firstSnapshotAt = null,
            backupExpectedSince = Instant.now().toString()))
    }

    private suspend fun files(account: SignedInAccount): DriveFiles {
        requireAccount(account)
        if (!authorization.available()) throw DriveFailure.UNAVAILABLE
        return try {
            DriveFiles(authorization.access(authorization.request(account.email), account.email))
        } catch (e: com.google.android.gms.common.api.ApiException) {
            if (e.statusCode == com.google.android.gms.common.api.CommonStatusCodes.SIGN_IN_REQUIRED) throw DriveFailure.ACCESS
            throw DriveFailure.UNAVAILABLE
        }
    }

    private suspend fun requireAccount(account: SignedInAccount) {
        currentCoroutineContext().ensureActive()
        if (settings.values.first().account?.id != account.id) throw DriveFailure.ACCESS
    }

    private suspend fun save(state: DriveStatus) {
        context.drivePrefs.edit { it[STATUS] = Json.encodeToString(state) }
    }

    private suspend fun <T> locked(work: suspend () -> T): T = withContext(Dispatchers.IO) {
        operation.withLock { work() }
    }

    private fun timeName() = "ahaarly-backup-${LocalDateTime.now().format(FILE_TIME)}.json"

    private companion object {
        // A My Drive connection and its last backup time belong to the old storage location.
        val STATUS = stringPreferencesKey("app_data_status")
        val RESTORE_OFFERED = stringPreferencesKey("restore_offered")
        val FILE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")
        const val WORK = "ahaarly-drive-backup"
    }
}

class DriveBackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        val container = (applicationContext as AhaarlyApp).container
        // QR-03: data that cannot be opened is never backed up as an empty log.
        if (!container.databaseGate.open()) return Result.success()
        container.drive.backUp(automatic = true, daily = !inputData.getBoolean("incremental_trigger", false))
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: DriveFailure) {
        if (INCREMENTAL_BACKUP_ENABLED && e.retryable && runAttemptCount < SYNC_MAX_RETRIES) Result.retry() else Result.success()
    } catch (_: IOException) {
        if (runAttemptCount < SYNC_MAX_RETRIES) Result.retry() else Result.success()
    }
}
