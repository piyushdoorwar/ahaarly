package com.piyushdoorwar.ahaarly.ui.settings

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.data.backup.BackupPreview
import com.piyushdoorwar.ahaarly.data.drive.DriveRestorePoint
import com.piyushdoorwar.ahaarly.data.drive.InvalidSyncFile
import com.piyushdoorwar.ahaarly.data.drive.DriveFailure
import com.piyushdoorwar.ahaarly.data.backup.InvalidBackup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class BackupStartup { RESTORING, READY, FAILED }

data class BackupCounts(val entries: Int, val days: Int, val foods: Int, val chats: Int, val missingLogEntries: Int)

data class BackupUiState(
    val busy: Boolean = false,
    val counts: BackupCounts? = null,
    val message: String? = null,
    val failed: Boolean = false,
    val olderDrivePoint: Boolean = false,
)

class BackupViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val repository = container.backup
    private val drive = container.drive
    internal val driveStatus = drive.status
    internal val pendingChanges = container.database.syncOutbox().observePending()
    internal val uploading = drive.uploading
    internal val driveAvailable get() = drive.authorization.available()
    private val _authorization = MutableStateFlow<PendingIntent?>(null)
    internal val authorization = _authorization.asStateFlow()
    private val _files = MutableStateFlow<List<DriveRestorePoint>?>(null)
    internal val files = _files.asStateFlow()
    private val _offerDriveRestore = MutableStateFlow(false)
    val offerDriveRestore = _offerDriveRestore.asStateFlow()
    private var connecting: SignedInAccount? = null
    private val _startup = MutableStateFlow(BackupStartup.RESTORING)
    val startup = _startup.asStateFlow()
    private val _state = MutableStateFlow(BackupUiState())
    val state = _state.asStateFlow()
    private var preview: BackupPreview? = null
    private var previewFromDrive: Boolean = false

    init { recover() }

    fun recover() {
        val retry = _startup.value == BackupStartup.FAILED
        _startup.value = BackupStartup.RESTORING
        viewModelScope.launch {
            _startup.value = try {
                repository.recover()
                _offerDriveRestore.value = driveAvailable && !drive.restoreOffered.first() && !repository.hasLocalData()
                if (retry) _state.value = BackupUiState(message = "Backup restored.")
                BackupStartup.READY
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                BackupStartup.FAILED
            }
        }
    }

    fun export(uri: Uri) = runBackup("Couldn't export the backup.") {
        repository.export(uri)
        container.telemetry.recordFeature("backup_completed", "backup", detail = "manual_export")
        _state.value = BackupUiState(message = "Backup exported.")
    }

    fun inspect(uri: Uri) = runBackup("Couldn't read this backup file.") {
        previewFromDrive = false
        showPreview(repository.inspect(uri))
    }

    private fun showPreview(inspected: BackupPreview, olderDrivePoint: Boolean = false) {
        preview = inspected
        val data = inspected.data
        val days = (data.entries.map { it.date } + data.drinks.map { it.date } + data.messages.map { it.date }).toSet().size
        _state.value = BackupUiState(counts = BackupCounts(data.entries.size + data.drinks.size,
            days, data.foods.size, data.conversations.size, inspected.missingLogEntries),
            olderDrivePoint = olderDrivePoint)
    }

    fun dismissDriveRestoreOffer() {
        _offerDriveRestore.value = false
        viewModelScope.launch { drive.dismissRestoreOffer() }
    }

    internal fun connectDrive(account: SignedInAccount) = runBackup("Couldn't connect Google Drive.") {
        val authorization = drive.authorization.request(account.email)
        val resolution = authorization.pendingIntent
        if (authorization.hasResolution() && resolution != null) {
            connecting = account
            _authorization.value = resolution
        } else {
            drive.connect(account, drive.authorization.access(authorization, account.email))
            _state.value = BackupUiState(message = "Google Drive connected.")
        }
    }

    internal fun authorizationStarted() { _authorization.value = null }

    internal fun finishDriveConnection(intent: Intent?) {
        val account = connecting ?: return
        connecting = null
        _state.value = BackupUiState()
        if (intent == null) return
        runBackup("Couldn't connect Google Drive.") {
            val authorization = drive.authorization.result(intent)
            drive.connect(account, drive.authorization.access(authorization, account.email))
            _state.value = BackupUiState(message = "Google Drive connected.")
        }
    }

    internal fun backUpNow() = runBackup("Couldn't back up to Drive.") {
        val uploaded = drive.backUp()
        _state.value = BackupUiState(message = if (uploaded) "Backed up to Google Drive." else "Your Drive backup is up to date.")
    }

    internal fun recordConnectedBackupSeen(account: SignedInAccount) {
        viewModelScope.launch {
            try {
                drive.recordConnectedBackupSeen(account)
            } catch (e: CancellationException) {
                throw e
            } catch (_: java.io.IOException) {
                // A future visit can retry recording the baseline.
            }
        }
    }

    internal fun listDriveBackups(account: SignedInAccount) = runBackup("Couldn't list Drive backups.") {
        _files.value = drive.list(account)
        _state.value = BackupUiState()
    }

    internal fun hideDriveBackups() { _files.value = null }

    internal fun inspectDrive(account: SignedInAccount, file: DriveRestorePoint) = runBackup("Couldn't read this Drive backup.") {
        hideDriveBackups()
        previewFromDrive = true
        showPreview(drive.inspect(account, file), olderDrivePoint = file.older && drive.status.first().owner == account.id)
    }

    internal fun disconnectDrive(account: SignedInAccount) = runBackup("Couldn't revoke Drive access. Try Disconnect again.") {
        drive.disconnect(account)
        _state.value = BackupUiState(message = "Google Drive disconnected.")
    }

    internal fun deleteDriveBackups(account: SignedInAccount) = runBackup("Couldn't delete the Drive backups.") {
        drive.deleteAll(account)
        _state.value = BackupUiState(message = "Drive backups deleted.")
    }

    fun cancelImport() {
        val inspected = preview ?: return
        preview = null
        _state.value = BackupUiState()
        viewModelScope.launch { repository.discard(inspected) }
    }

    fun restore(onRestored: () -> Unit) {
        val inspected = preview ?: return
        val fromDrive = previewFromDrive
        runBackup("Couldn't restore the backup.") {
            preview = null
            try {
                drive.restore(inspected)
            } catch (e: Exception) {
                if (repository.hasPendingRestore()) {
                    _startup.value = BackupStartup.FAILED
                    return@runBackup
                }
                throw e
            }
            container.telemetry.recordFeature(
                "backup_completed", "backup", detail = if (fromDrive) "drive_restore" else "manual_import",
            )
            _state.value = BackupUiState(message = "Backup restored.")
            onRestored()
        }
    }

    private fun runBackup(error: String, work: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.value = BackupUiState(busy = true)
        viewModelScope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidBackup) {
                _state.value = BackupUiState(message = e.message, failed = true)
            } catch (e: InvalidSyncFile) {
                _state.value = BackupUiState(message = e.message, failed = true)
            } catch (e: DriveFailure) {
                _state.value = BackupUiState(message = e.message, failed = true)
            } catch (_: Exception) {
                _state.value = BackupUiState(message = error, failed = true)
            }
        }
    }
}
