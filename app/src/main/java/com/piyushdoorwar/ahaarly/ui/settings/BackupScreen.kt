package com.piyushdoorwar.ahaarly.ui.settings

import android.app.Activity
import android.text.format.Formatter
import androidx.activity.result.IntentSenderRequest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.data.drive.REVOKE_FAILED
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun BackupScreen(
    vm: BackupViewModel, account: SignedInAccount, onBack: () -> Unit, canRestore: Boolean, onRestored: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val context = LocalContext.current
    val drive by vm.driveStatus.collectAsStateWithLifecycle(initialValue = null)
    val authorization by vm.authorization.collectAsStateWithLifecycle()
    val driveFiles by vm.files.collectAsStateWithLifecycle()
    val connected = drive?.owner == account.id && drive?.error != REVOKE_FAILED
    val disconnectPending = drive?.owner == account.id && drive?.error == REVOKE_FAILED
    var deleteDrive by rememberSaveable { mutableStateOf(false) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        vm.finishDriveConnection(result.data.takeIf { result.resultCode == Activity.RESULT_OK })
    }
    LaunchedEffect(authorization) {
        authorization?.let { pending ->
            vm.authorizationStarted()
            try {
                consent.launch(IntentSenderRequest.Builder(pending.intentSender).build())
            } catch (_: Exception) {
                vm.finishDriveConnection(null)
            }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(vm::export)
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::inspect) }
    val close = { if (!state.busy) { vm.cancelImport(); onBack() } }
    BackHandler(enabled = state.busy) { }
    SettingsPage("Backup", close) {
        item {
            Text("Back up chats, saved foods, entries, and profile to a JSON file. Your API key stays on this device.",
                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
        item {
            PrimaryButton(onClick = { export.launch("ahaarly-backup-${LocalDate.now()}.json") },
                modifier = Modifier.fillMaxWidth(), enabled = !state.busy) { Text("Export backup") }
        }
        item {
            OutlinedButton(onClick = { import.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                modifier = Modifier.fillMaxWidth(), enabled = !state.busy && canRestore) { Text("Import backup") }
            if (!canRestore) Text("Wait for the current chat or save to finish before restoring.", color = colors.muted,
                style = MaterialTheme.typography.bodySmall)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Google Drive", style = MaterialTheme.typography.titleMedium)
                when {
                    !vm.driveAvailable -> Text("Google Drive backup needs Google Play services.", color = colors.muted)
                    connected -> {
                        Text(account.email)
                        drive?.lastTime?.let { time ->
                            Text("Last backup ${formatDriveTime(Instant.parse(time))} · ${Formatter.formatFileSize(context, drive?.lastSize ?: 0)}")
                        }
                        drive?.error?.let { Text(it, color = colors.warning) }
                        if (drive?.error == "Access was removed; connect again.") {
                            TextButton(onClick = { vm.connectDrive(account) }, enabled = !state.busy) { Text("Connect again") }
                        }
                        OutlinedButton(onClick = vm::backUpNow, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                            Text("Back up now")
                        }
                        OutlinedButton(onClick = { vm.listDriveBackups(account) }, enabled = !state.busy && canRestore,
                            modifier = Modifier.fillMaxWidth()) { Text("Restore from Drive") }
                        TextButton(onClick = { vm.disconnectDrive(account) }, enabled = !state.busy) { Text("Disconnect") }
                        TextButton(onClick = { deleteDrive = true }, enabled = !state.busy) {
                            Text("Delete backups from Drive", color = colors.danger)
                        }
                    }
                    disconnectPending -> {
                        Text(REVOKE_FAILED, color = colors.warning)
                        TextButton(onClick = { vm.disconnectDrive(account) }, enabled = !state.busy) { Text("Disconnect") }
                    }
                    else -> {
                        Text("Keep up to five backups in hidden storage in your Google account. Restore them here.", color = colors.muted)
                        OutlinedButton(onClick = { vm.connectDrive(account) }, enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth()) { Text("Connect Google Drive") }
                    }
                }
            }
        }
        if (state.busy) item { CircularProgressIndicator(modifier = Modifier.padding(8.dp)) }
        state.message?.let { message -> item { Text(message, color = if (state.failed) colors.warning else colors.muted) } }
    }
    driveFiles?.let { files ->
        AlertDialog(onDismissRequest = vm::hideDriveBackups, title = { Text("Restore from Drive") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (files.isEmpty()) Text("No Ahaarly backups found for this Google account.")
                    files.forEach { file ->
                        TextButton(onClick = { vm.inspectDrive(account, file) }, enabled = canRestore && !state.busy) {
                            Text("${formatDriveTime(file.created)} · ${Formatter.formatFileSize(context, file.bytes)}")
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = vm::hideDriveBackups) { Text("Cancel") } })
    }
    if (deleteDrive) AlertDialog(
        onDismissRequest = { deleteDrive = false }, title = { Text("Delete backups from Drive?") },
        text = { Text("This permanently deletes Ahaarly's backup copies from Google Drive.") },
        confirmButton = { TextButton(onClick = { deleteDrive = false; vm.deleteDriveBackups(account) }) {
            Text("Delete backups", color = colors.danger)
        } }, dismissButton = { TextButton(onClick = { deleteDrive = false }) { Text("Cancel") } },
    )
    state.counts?.let { counts ->
        AlertDialog(onDismissRequest = vm::cancelImport, title = { Text("Replace local data?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.backup_counts,
                        pluralStringResource(R.plurals.backup_entries, counts.entries, counts.entries),
                        pluralStringResource(R.plurals.backup_days, counts.days, counts.days),
                        pluralStringResource(R.plurals.backup_saved_foods, counts.foods, counts.foods),
                        pluralStringResource(R.plurals.backup_chats, counts.chats, counts.chats)))
                    Text("This replaces the data currently on this device with the contents of the backup.")
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.restore(onRestored) }, enabled = canRestore) {
                    Text("Replace and restore", color = colors.danger)
                }
            },
            dismissButton = { TextButton(onClick = vm::cancelImport) { Text("Cancel") } })
    }
}

@Composable
fun BackupRecoveryScreen(failed: Boolean, retry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (!failed) CircularProgressIndicator()
        else {
            Text("Couldn't finish restoring the backup.")
            PrimaryButton(retry) { Text("Retry restore") }
        }
    }
}

private fun formatDriveTime(time: Instant): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .format(time.atZone(ZoneId.systemDefault()))
