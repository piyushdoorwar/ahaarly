package com.piyushdoorwar.ahaarly.data.drive

import android.content.Context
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val REVOKE_FAILED = "Couldn't revoke Drive access. Try Disconnect again."

private val Context.drivePrefs by preferencesDataStore("drive_backup")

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
) {
    /** BK-14: a matching existing backup is verified without uploading a duplicate. */
    fun overdueSince(now: Instant): Instant? {
        if (owner == null || error != null) return null
        val anchor = listOfNotNull(lastVerifiedAt, lastTime, backupExpectedSince)
            .mapNotNull { runCatching { Instant.parse(it) }.getOrNull() }.maxOrNull() ?: return null
        return anchor.takeIf { Duration.between(it, now) >= Duration.ofDays(3) }
    }
}

internal class DriveBackup(
    private val context: Context,
    private val backup: BackupRepository,
    private val settings: SettingsStore,
    private val telemetry: AppTelemetry? = null,
) {
    val authorization = DriveAuthorization(context)
    private val operation = Mutex()
    val status = context.drivePrefs.data.map { prefs ->
        prefs[STATUS]?.let { Json.decodeFromString<DriveStatus>(it) } ?: DriveStatus()
    }
    val restoreOffered = context.drivePrefs.data.map { it[RESTORE_OFFERED] == "yes" }

    suspend fun dismissRestoreOffer() {
        context.drivePrefs.edit { it[RESTORE_OFFERED] = "yes" }
    }

    suspend fun connect(account: SignedInAccount, accessToken: String) = locked {
        requireAccount(account)
        DriveFiles(accessToken).backups()
        val previous = status.first()
        val now = Instant.now().toString()
        save(if (previous.owner == account.id) previous.copy(email = account.email, error = null,
            backupExpectedSince = previous.backupExpectedSince ?: previous.lastTime ?: now,
            deviceId = previous.deviceId ?: java.util.UUID.randomUUID().toString())
            else DriveStatus(owner = account.id, email = account.email, backupExpectedSince = now,
                deviceId = java.util.UUID.randomUUID().toString()))
        val request = PeriodicWorkRequestBuilder<DriveBackupWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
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

    /** True when a new file was uploaded, false when nothing changed or Drive is disconnected. */
    suspend fun backUp(): Boolean = locked {
        val current = status.first()
        if (current.error == REVOKE_FAILED) return@locked false
        val account = settings.values.first().account?.takeIf { it.id == current.owner } ?: return@locked false
        try {
            val drive = files(account)
            val existing = drive.backups()
            val local = Files.createTempFile(context.cacheDir.toPath(), "drive-export-", ".json").toFile()
            try {
                val fingerprint = backup.export(local)
                requireAccount(account)
                currentCoroutineContext().ensureActive()
                val same = existing.firstOrNull()?.takeIf { it.fingerprint == fingerprint }
                val latest = same ?: drive.upload(timeName(), local, fingerprint)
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
            save(status.first().copy(error = if (e is DriveFailure) e.message else "No connection. Try again."))
            throw e
        } catch (e: Exception) {
            telemetry?.recordError("drive_backup_error", "backup", e)
            save(status.first().copy(error = DriveFailure.UNAVAILABLE.message))
            throw DriveFailure.UNAVAILABLE
        }
    }

    /** Storage engine entry point; scheduling and migration policy are added in DS-07/16. */
    internal suspend fun incrementalBackUp(
        source: SyncSource, deviceLabel: String, appVersion: String,
    ): SyncHead? = locked {
        val current = status.first()
        if (current.error == REVOKE_FAILED) return@locked null
        val account = settings.values.first().account?.takeIf { it.id == current.owner } ?: return@locked null
        val device = current.deviceId ?: java.util.UUID.randomUUID().toString().also {
            save(current.copy(deviceId = it))
        }
        val drive = files(account)
        val store = DriveSyncObjectStore(drive, device, context.cacheDir) { requireAccount(account) }
        IncrementalUploader(source, store, device, deviceLabel, appVersion).upload()
    }

    suspend fun list(account: SignedInAccount) = locked {
        files(account).backups()
    }

    suspend fun inspect(account: SignedInAccount, file: DriveBackupFile) = locked {
        val drive = files(account)
        val local = Files.createTempFile(context.cacheDir.toPath(), "drive-import-", ".json").toFile()
        try {
            drive.download(file, local)
            requireAccount(account)
            backup.inspect(local)
        } finally {
            local.delete()
        }
    }

    suspend fun deleteAll(account: SignedInAccount) = locked {
        val drive = files(account)
        drive.backups().forEach {
            requireAccount(account)
            drive.delete(it.id)
        }
        save(status.first().copy(lastTime = null, lastSize = 0, error = null, lastVerifiedAt = null,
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
        (applicationContext as AhaarlyApp).container.drive.backUp()
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: DriveFailure) {
        Result.success() // A grant or quota change needs user action. The next daily run checks again.
    } catch (_: IOException) {
        if (runAttemptCount < 3) Result.retry() else Result.success()
    }
}
