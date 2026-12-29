package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.LocalDate
import com.piyushdoorwar.ahaarly.core.export.FoodLogCsv
import com.piyushdoorwar.ahaarly.core.storage.NotEnoughSpace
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
import com.piyushdoorwar.ahaarly.data.backup.RestoreNeedsRecovery
import com.piyushdoorwar.ahaarly.data.backup.RestorePreviewExpired
import com.piyushdoorwar.ahaarly.data.backup.RestoreReviewChanged
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** BK-05a / LK-27: an already reviewed backup can become unavailable while its dialog is open. */
internal fun restoreBlockReason(canRestore: Boolean, busy: Boolean): String? = when {
    busy -> "Wait for the backup operation to finish."
    !canRestore -> "Wait for the current chat or save to finish before restoring."
    else -> null
}

enum class BackupStartup { RESTORING, READY, FAILED }

data class BackupCounts(val entries: Int, val days: Int, val foods: Int, val chats: Int, val missingLogEntries: Int)

internal fun BackupPreview.counts(): BackupCounts {
    val days = (data.entries.map { it.date } + data.drinks.map { it.date } + data.messages.map { it.date }).toSet().size
    return BackupCounts(data.entries.size + data.drinks.size, days, data.foods.size, data.conversations.size, missingLogEntries)
}

private const val EXPORT_PROGRESS = "Exporting backup…"

data class BackupUiState(
    val busy: Boolean = false,
    val counts: BackupCounts? = null,
    val message: String? = null,
    val failed: Boolean = false,
    val olderDrivePoint: Boolean = false,
    val progress: String? = null,
    val driveAction: DriveActionFeedback? = null,
    val driveBackup: Boolean = false,
    /** BK-14: when a failure happened, so a later successful backup can replace it on screen. */
    val failedAt: java.time.Instant? = null,
    /** BK-30: this phone holds something a restore would replace. */
    val canExportFirst: Boolean = false,
    val exportNote: String? = null,
    val exportFailed: Boolean = false,
    /** BK-31: this question takes back the restore that ran then. */
    val undoing: java.time.Instant? = null,
    /** BK-31: the safety copy could not be written, so this restore would have no undo. */
    val noUndo: Boolean = false,
) {
    val exportingFirst get() = busy && progress == EXPORT_PROGRESS
    internal fun exportFirst() = copy(busy = true, progress = EXPORT_PROGRESS, message = null, failed = false, exportNote = null, exportFailed = false)
    internal fun exportFirstDone(problem: String? = null) = copy(busy = false, progress = null,
        exportNote = problem ?: "Backup exported.", exportFailed = problem != null)
    internal fun restoring() = copy(busy = true, message = null, failed = false, progress = "Restoring backup…", exportNote = null)
    /** BK-31: said before anything is replaced; the same button then goes on without a copy. */
    internal fun withoutUndo() = copy(busy = false, progress = null, message = null, failed = false, noUndo = true)
    internal fun retryableFailure(reason: String) = copy(busy = false, message = reason, failed = true, progress = null)
}

class BackupViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val repository = container.backup
    private val drive = container.drive
    internal val driveStatus = drive.status
    internal val pendingChanges = container.database.syncOutbox().observePending()
    internal val uploading = drive.uploading
    internal val transferProgress = drive.transferProgress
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
    private val _undoable = MutableStateFlow<java.time.Instant?>(null)
    /** BK-31: when the last restore ran, while Undo last restore is offered. */
    internal val undoable = _undoable.asStateFlow()
    private var preview: BackupPreview? = null
    private var previewFromDrive: Boolean = false
    private var recoveryJob: Job? = null
    private val _recoveredRestore = MutableStateFlow(false)
    internal val recoveredRestore = _recoveredRestore.asStateFlow()
    internal fun acknowledgeRecoveredRestore() { _recoveredRestore.value = false }

    init { recover() }

    fun recover() {
        if (recoveryJob?.isActive == true || _state.value.busy) return
        val retry = _startup.value == BackupStartup.FAILED
        _startup.value = BackupStartup.RESTORING
        recoveryJob = viewModelScope.launch {
            _startup.value = try {
                // QR-03: a restore from the recovery screen replaced the data, like an interrupted one.
                val recovered = repository.recover() || container.databaseGate.takeRestored()
                if (recovered || retry) {
                    // A possibly committed replacement must invalidate stale UI drafts, even
                    // when recovery finds no pending marker left.
                    _recoveredRestore.value = true
                    _state.value = BackupUiState(message = if (recovered) "Backup restored."
                        else "Local data is ready. Check your data before restoring again.")
                    if (recovered) bestEffort { drive.dismissRestoreOffer() }
                }
                _offerDriveRestore.value = try {
                    driveAvailable && !drive.restoreOffered.first() && !repository.hasLocalData()
                } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
                bestEffort { _undoable.value = repository.undoableRestore() }
                BackupStartup.READY
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                BackupStartup.FAILED
            }
        }
    }

    fun export(uri: Uri) = runBackup(EXPORT_PROGRESS, "Couldn't export the backup.") {
        repository.export(uri)
        bestEffort { container.telemetry.recordFeature("backup_completed", "backup", detail = "manual_export") }
        _state.value = BackupUiState(message = "Backup exported.")
    }

    /** BK-29: the food days of a choice, or null when nothing was logged in them. */
    internal fun prepareFoodLog(range: FoodLogCsv.Range, ready: (ClosedRange<LocalDate>) -> Unit) = runBackup("Reading the food log…", "Couldn't read the food log. Try again.") {
        val logged = repository.foodLogLines().map { LocalDate.parse(it.day) }
        val days = FoodLogCsv.days(range, DayBoundary.dayOf(java.time.Instant.now(), java.time.ZoneId.systemDefault()), logged)
        if (logged.none { it in days }) _state.value = BackupUiState(message = "Nothing is logged in that time.")
        else { _state.value = BackupUiState(); ready(days) }
    }

    internal fun exportFoodLog(uri: Uri, days: ClosedRange<LocalDate>) = runBackup("Writing the spreadsheet…", "Couldn't write the spreadsheet.") {
        repository.exportFoodLog(uri, days)
        _state.value = BackupUiState(message = "Food log saved as a spreadsheet.")
    }

    fun inspect(uri: Uri) = runBackup("Reading backup…", "Couldn't read this backup file.") {
        val inspected = repository.inspect(uri)
        previewFromDrive = false
        showPreview(inspected)
    }

    /** BK-30: writes the ordinary backup, then the same question again. It never starts the restore. */
    fun exportBeforeRestore(uri: Uri) {
        val before = _state.value
        if (preview == null || before.busy || before.counts == null || _startup.value != BackupStartup.READY) return
        _state.value = before.exportFirst()
        viewModelScope.launch {
            _state.value = try {
                repository.export(uri)
                before.exportFirstDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                before.exportFirstDone(if (e is NotEnoughSpace) e.message else "Couldn't export the backup. Nothing was replaced. Try again.")
            }
        }
    }

    /** BK-31: the 7 days can end while the app stays open. */
    internal fun refreshUndo() { viewModelScope.launch { bestEffort { _undoable.value = repository.undoableRestore() } } }

    internal fun inspectUndo() {
        val made = _undoable.value ?: return
        runBackup("Reading backup…", "Couldn't read the copy from before the restore.") {
            val inspected = repository.inspectUndo()
            previewFromDrive = false
            showPreview(inspected, undoing = made)
        }
    }

    private suspend fun showPreview(inspected: BackupPreview, olderDrivePoint: Boolean = false,
        undoing: java.time.Instant? = null, noUndo: Boolean = false) {
        preview = inspected
        _state.value = BackupUiState(counts = inspected.counts(), olderDrivePoint = olderDrivePoint, undoing = undoing, noUndo = noUndo,
            canExportFirst = repository.hasDataToExport())
    }

    fun dismissDriveRestoreOffer() {
        _offerDriveRestore.value = false
        viewModelScope.launch { drive.dismissRestoreOffer() }
    }

    internal fun connectDrive(account: SignedInAccount) = runBackup("Connecting Google Drive…", "Couldn't connect Google Drive.") {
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
        runBackup("Connecting Google Drive…", "Couldn't connect Google Drive.") {
            val authorization = drive.authorization.result(intent)
            drive.connect(account, drive.authorization.access(authorization, account.email))
            _state.value = BackupUiState(message = "Google Drive connected.")
        }
    }

    internal fun backUpNow() = runBackup("Backing up to Drive…", "Couldn't back up to Drive.", driveBackup = true) {
        drive.backUp()
        _state.value = BackupUiState(driveBackup = true)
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

    internal fun listDriveBackups(account: SignedInAccount) = runBackup("Finding Drive backups…", "Couldn't list Drive backups.") {
        _files.value = drive.list(account)
        _state.value = BackupUiState()
    }

    internal fun hideDriveBackups() { _files.value = null }

    internal fun inspectDrive(account: SignedInAccount, file: DriveRestorePoint) = runBackup("Downloading and inspecting backup…", "Couldn't read this Drive backup.") {
        val older = file.older && drive.status.first().owner == account.id
        val inspected = drive.inspect(account, file)
        hideDriveBackups()
        previewFromDrive = true
        showPreview(inspected, olderDrivePoint = older)
    }

    internal fun openDriveAction(account: SignedInAccount, action: DriveDestructiveAction) {
        if (_state.value.busy || preview != null || _files.value != null ||
            connecting != null || _startup.value != BackupStartup.READY) return
        _state.value = BackupUiState(driveAction = DriveActionFeedback(account.id, action))
    }

    internal fun dismissDriveAction() {
        val current = _state.value
        if (!current.busy && current.driveAction != null) _state.value = BackupUiState()
    }

    internal fun clearStaleDriveAction(accountId: String) {
        val current = _state.value
        if (!current.busy && current.driveAction?.accountId?.let { it != accountId } == true) {
            _state.value = BackupUiState()
        }
    }

    internal fun confirmDriveAction(account: SignedInAccount) {
        val current = _state.value
        val feedback = current.driveAction ?: return
        val started = feedback.start(account.id)
        if (started == feedback || current.busy || preview != null ||
            connecting != null || _startup.value != BackupStartup.READY) return
        _state.value = BackupUiState(busy = true, progress = feedback.action.progress, driveAction = started)
        viewModelScope.launch {
            try {
                if (container.settings.values.first().account?.id != account.id) {
                    _state.value = BackupUiState(message = "Google account changed. Open Backup again.", failed = true)
                    return@launch
                }
                when (feedback.action) {
                    DriveDestructiveAction.DISCONNECT -> drive.disconnect(account)
                    DriveDestructiveAction.DELETE_BACKUPS -> drive.deleteAll(account)
                }
                _state.value = BackupUiState(message = feedback.action.success)
            } catch (e: CancellationException) {
                _state.value = BackupUiState(driveAction = started.fail())
                throw e
            } catch (_: Exception) {
                _state.value = BackupUiState(driveAction = started.fail())
            }
        }
    }

    fun cancelImport() {
        if (_state.value.busy) return
        val inspected = preview ?: return
        preview = null
        _state.value = BackupUiState()
        viewModelScope.launch { bestEffort { repository.discard(inspected) }; bestEffort { repository.abandonUndo() } }
    }

    fun restore(onRestored: () -> Unit) {
        val inspected = preview ?: return
        if (_state.value.busy || _startup.value != BackupStartup.READY) return
        val fromDrive = previewFromDrive
        val before = _state.value
        container.messages.endWait()
        _state.value = before.restoring()
        viewModelScope.launch {
            // BK-31: my own copy comes first, so nothing is replaced before I know there is no undo.
            if (before.noUndo) bestEffort { repository.abandonUndo() }
            else {
                try {
                    repository.prepareUndo()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _state.value = before.withoutUndo()
                    return@launch
                }
            }
            val scheduled = try {
                drive.restore(inspected)
            } catch (e: RestoreReviewChanged) {
                showPreview(e.preview, olderDrivePoint = before.olderDrivePoint, undoing = before.undoing, noUndo = before.noUndo)
                _state.value = _state.value.retryableFailure(requireNotNull(e.message))
                return@launch
            } catch (e: RestorePreviewExpired) {
                preview = null
                _state.value = BackupUiState(message = e.message, failed = true)
                bestEffort { repository.discard(inspected) }
                return@launch
            } catch (_: RestoreNeedsRecovery) {
                preview = null
                _state.value = BackupUiState()
                _startup.value = BackupStartup.FAILED
                return@launch
            } catch (e: CancellationException) {
                // If cancellation races with completion, only recovery may decide what remains.
                preview = null
                _state.value = BackupUiState()
                _startup.value = BackupStartup.FAILED
                throw e
            } catch (e: Exception) {
                val reason = if (e is DriveFailure || e is InvalidBackup || e is InvalidSyncFile || e is NotEnoughSpace)
                    e.message.orEmpty() else "Couldn't restore the backup."
                _state.value = before.retryableFailure("$reason The inspected backup is still available. Try again or cancel.")
                return@launch
            }
            // Local restore succeeded. Analytics, scheduling and navigation are not commit steps.
            preview = null
            bestEffort { _undoable.value = repository.undoableRestore() }
            _state.value = BackupUiState(message = if (before.undoing != null) "Your data from before the restore is back."
                else if (scheduled) "Backup restored."
                else "Backup restored. Drive scheduling couldn't finish; open Backup to back up again.")
            _offerDriveRestore.value = false
            onRestored()
            bestEffort {
                container.telemetry.recordFeature(
                    "backup_completed", "backup", detail = if (fromDrive) "drive_restore" else "manual_import",
                )
            }
        }
    }

    private suspend fun bestEffort(work: suspend () -> Unit) {
        try { work() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }

    private fun runBackup(progress: String, error: String, driveBackup: Boolean = false, work: suspend () -> Unit) {
        if (_state.value.busy || _state.value.driveAction != null || preview != null || _startup.value != BackupStartup.READY) return
        _state.value = BackupUiState(busy = true, progress = progress, driveBackup = driveBackup)
        viewModelScope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidBackup) {
                _state.value = BackupUiState(message = e.message, failed = true, failedAt = java.time.Instant.now())
            } catch (e: InvalidSyncFile) {
                _state.value = BackupUiState(message = e.message, failed = true, failedAt = java.time.Instant.now())
            } catch (e: NotEnoughSpace) {
                _state.value = BackupUiState(message = e.message, failed = true, failedAt = java.time.Instant.now())
            } catch (e: DriveFailure) {
                _state.value = BackupUiState(message = e.message, failed = true, failedAt = java.time.Instant.now())
            } catch (_: Exception) {
                _state.value = BackupUiState(message = error, failed = true, failedAt = java.time.Instant.now())
            } finally {
                if (_state.value.busy || driveBackup) _state.value = _state.value.copy(busy = false, progress = null, driveBackup = driveBackup)
            }
        }
    }
}

/** BK-31, UC-24: what the question says is replaced, and whether it can be taken back. [at] is the restore being undone. */
internal fun restoreQuestion(state: BackupUiState, at: String?): String = listOfNotNull(
    if (state.undoing != null) "This replaces the data currently on this device with your data from before the restore on $at. Photos don't come back."
    else "This replaces the data currently on this device with the contents of the backup.",
    when {
        !state.canExportFirst -> null
        state.noUndo -> "It can't be undone."
        else -> "You can undo it for 7 days in Settings > Backup, without photos."
    },
).joinToString(" ")

internal const val NO_UNDO = "Couldn't keep a copy of your current data, so there will be no undo. Free some space, or go on without it."
