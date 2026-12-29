package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import com.piyushdoorwar.ahaarly.ui.components.FormSheet
import com.piyushdoorwar.ahaarly.core.storage.NotEnoughSpace
import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.data.backup.BackupPreview
import com.piyushdoorwar.ahaarly.data.backup.InvalidBackup
import com.piyushdoorwar.ahaarly.data.drive.DriveFailure
import com.piyushdoorwar.ahaarly.data.drive.DriveRestorePoint
import com.piyushdoorwar.ahaarly.data.drive.InvalidSyncFile
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class DatabaseRecoveryState(
    val account: SignedInAccount? = null,
    val progress: String? = null,
    val message: String? = null,
    val failed: Boolean = false,
    val points: List<DriveRestorePoint>? = null,
    val counts: BackupCounts? = null,
)

/** QR-03: the four choices when the data cannot be opened. None of them deletes the damaged file. */
internal class DatabaseRecoveryViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val recovery = container.databaseRecovery
    private val _state = MutableStateFlow(DatabaseRecoveryState())
    val state = _state.asStateFlow()
    private var preview: BackupPreview? = null

    init {
        viewModelScope.launch {
            try { recovery.driveAccount()?.let { _state.value = _state.value.copy(account = it) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Without Drive the other three choices remain. */ }
        }
    }

    fun retry() = run("Opening your data…", "Still can't open the data. It is unchanged on this phone.") {
        recovery.reset()
        if (!container.databaseGate.retry()) throw IllegalStateException()
        null
    }

    fun saveCopy(uri: Uri) = run("Saving a copy…", "Couldn't save the copy. Choose another place, then try again.") {
        recovery.saveCopy(uri)
        "Copy saved."
    }

    fun inspect(uri: Uri) = run("Reading backup…", "Couldn't read this backup file. Choose another file.") {
        show(recovery.inspect(uri))
        null
    }

    fun findDriveBackups() {
        val account = _state.value.account ?: return
        run("Finding Drive backups…", "Couldn't list Drive backups. Check your connection and retry.") {
            _state.value = _state.value.copy(points = recovery.driveBackups(account))
            null
        }
    }

    fun inspect(point: DriveRestorePoint) {
        val account = _state.value.account ?: return
        _state.value = _state.value.copy(points = null)
        run("Downloading and inspecting backup…", "Couldn't read this Drive backup. Check your connection and retry.") {
            show(recovery.inspect(account, point))
            null
        }
    }

    fun hideDriveBackups() { _state.value = _state.value.copy(points = null) }

    private fun show(inspected: BackupPreview) {
        preview = inspected
        _state.value = _state.value.copy(counts = inspected.counts())
    }

    fun cancelRestore() {
        if (_state.value.progress != null) return
        val inspected = preview
        preview = null
        _state.value = _state.value.copy(counts = null)
        if (inspected != null) viewModelScope.launch { runCatching { recovery.discard(inspected) } }
    }

    fun restore() {
        val inspected = preview ?: return
        run("Restoring backup…", "Couldn't restore the backup. Your data is unchanged on this phone. Try again.") {
            preview = null
            _state.value = _state.value.copy(counts = null)
            try {
                if (!recovery.restore(inspected)) throw IllegalStateException()
            } catch (e: Exception) {
                recovery.reset()
                throw e
            }
            null
        }
    }

    private fun run(progress: String, error: String, work: suspend () -> String?) {
        if (_state.value.progress != null) return
        _state.value = _state.value.copy(progress = progress, message = null, failed = false)
        viewModelScope.launch {
            try {
                val done = work()
                _state.value = _state.value.copy(progress = null, message = done)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = e.message.takeIf { e is InvalidBackup || e is InvalidSyncFile || e is DriveFailure || e is NotEnoughSpace }
                _state.value = _state.value.copy(progress = null, message = reason ?: error, failed = true)
            }
        }
    }
}

@Composable
internal fun DatabaseRecoveryScreen(vm: DatabaseRecoveryViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::inspect) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(vm::saveCopy) }
    DatabaseRecoveryContent(state, onRetry = vm::retry, onDrive = vm::findDriveBackups,
        onFile = { open.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
        onSaveCopy = { save.launch("ahaarly-damaged-${LocalDate.now()}.zip") },
        onPoint = vm::inspect, onHidePoints = vm::hideDriveBackups, onRestore = vm::restore, onCancel = vm::cancelRestore)
}

@Composable
internal fun DatabaseRecoveryContent(
    state: DatabaseRecoveryState, onRetry: () -> Unit, onDrive: () -> Unit, onFile: () -> Unit, onSaveCopy: () -> Unit,
    onPoint: (DriveRestorePoint) -> Unit, onHidePoints: () -> Unit, onRestore: () -> Unit, onCancel: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val idle = state.progress == null
    Box(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(AhaarlySpacing.xl),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            Text("Ahaarly can't open its data on this phone.", Modifier.semantics { heading() },
                color = colors.ink, style = MaterialTheme.typography.titleLarge)
            Text("Nothing has been deleted.", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            PrimaryButton(onRetry, Modifier.fillMaxWidth(), enabled = idle) { Text("Retry") }
            if (state.account != null) OutlinedButton(onDrive, Modifier.fillMaxWidth(), enabled = idle) { Text("Restore from Google Drive") }
            OutlinedButton(onFile, Modifier.fillMaxWidth(), enabled = idle) { Text("Restore from a file") }
            OutlinedButton(onSaveCopy, Modifier.fillMaxWidth(), enabled = idle) { Text("Save a copy") }
            state.progress?.let {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    ActivityProgress()
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.muted)
                }
            }
            state.message?.let {
                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = if (state.failed) colors.warning else colors.muted)
            }
        }
    }
    state.points?.let { points ->
        FormSheet(ownScroll = true, onDismissRequest = onHidePoints, title = { Text("Restore from Google Drive") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (points.isEmpty()) Text("No Ahaarly backups found for this Google account.")
                    points.forEach { point ->
                        TextButton(onClick = { onPoint(point) }) {
                            Text("${point.label} · " + DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                                .format(point.date.atZone(ZoneId.systemDefault())))
                        }
                    }
                }
            }, dismissButton = { BackupDialogCancel(onHidePoints, enabled = true) })
    }
    state.counts?.let { counts ->
        AskDialog(onDismissRequest = onCancel, title = { Text("Restore this backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    Text(stringResource(R.string.backup_counts,
                        pluralStringResource(R.plurals.backup_entries, counts.entries, counts.entries),
                        pluralStringResource(R.plurals.backup_days, counts.days, counts.days),
                        pluralStringResource(R.plurals.backup_saved_foods, counts.foods, counts.foods),
                        pluralStringResource(R.plurals.backup_chats, counts.chats, counts.chats)))
                    com.piyushdoorwar.ahaarly.ui.components.CoveredTapNotice()
                    Text("The data that can't be opened is kept on this phone for 30 days, then deleted.")
                    Text(stringResource(R.string.backup_health_connect_preserved))
                }
            },
            confirmButton = { TextButton(onRestore) { Text("Restore") } },
            dismissButton = { BackupDialogCancel(onCancel, enabled = true) })
    }
}
