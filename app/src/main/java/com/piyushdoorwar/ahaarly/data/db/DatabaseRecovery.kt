package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.storage.StorageSpace
import android.provider.DocumentsContract
import android.content.Context
import android.net.Uri
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.data.backup.BackupPreview
import com.piyushdoorwar.ahaarly.data.backup.BackupRepository
import com.piyushdoorwar.ahaarly.data.backup.RestoreNeedsRecovery
import com.piyushdoorwar.ahaarly.data.backup.SyncSettingsTracker
import com.piyushdoorwar.ahaarly.data.drive.DriveBackup
import com.piyushdoorwar.ahaarly.data.drive.DriveRestorePoint
import com.piyushdoorwar.ahaarly.data.drive.REVOKE_FAILED
import com.piyushdoorwar.ahaarly.data.drive.RoomSyncSource
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** QR-03: the ordinary backup reader and writer over a second database, while the damaged one is left alone. */
internal class DatabaseRecovery(
    private val context: Context, private val gate: DatabaseGate, private val settings: SettingsStore,
    private val photos: PhotoStore, private val version: String,
) {
    private class Session(val database: AhaarlyDatabase, val backup: BackupRepository, val drive: DriveBackup)
    private var session: Session? = null

    private val opening = Mutex()

    private suspend fun session(): Session = opening.withLock {
        session ?: run {
            val database = gate.openForRestore()
            val backup = BackupRepository(context, database, settings, photos)
            val source = RoomSyncSource(database, SyncSettingsTracker(database, settings), photos, context.cacheDir)
            Session(database, backup, DriveBackup(context, backup, settings, source, version)).also { session = it }
        }
    }

    /** The signed-in account when Drive backup was connected for it, otherwise null. */
    suspend fun driveAccount(): SignedInAccount? {
        val drive = session().drive
        val status = drive.status.first()
        val account = settings.values.first().account ?: return null
        return account.takeIf { it.id == status.owner && status.error != REVOKE_FAILED && drive.authorization.available() }
    }

    suspend fun driveBackups(account: SignedInAccount) = session().drive.list(account)
    suspend fun inspect(uri: Uri): BackupPreview = session().backup.inspect(uri)
    suspend fun inspect(account: SignedInAccount, point: DriveRestorePoint) = session().drive.inspect(account, point)
    suspend fun discard(preview: BackupPreview) = session().backup.discard(preview)

    suspend fun restore(preview: BackupPreview): Boolean = withContext(NonCancellable) {
        val current = session()
        try {
            current.drive.restore(preview)
        } catch (e: RestoreNeedsRecovery) {
            // The rows are in; only the settings step was left.
            if (!current.backup.recover()) throw e
        }
        session = null
        gate.adopt(current.database)
    }

    /** Drops the half-built copy, so the next attempt starts from an empty one. */
    suspend fun reset() = withContext(Dispatchers.IO + NonCancellable) {
        session?.let { runCatching { it.database.close() } }
        session = null
        gate.files.deleteRestored()
    }

    suspend fun saveCopy(uri: Uri) = withContext(Dispatchers.IO) {
        StorageSpace.require(context.filesDir, gate.files.size())
        try {
            gate.files.copyTo(context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException())
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            throw e
        }
    }
}
