package com.piyushdoorwar.ahaarly.ui.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.data.drive.REVOKE_FAILED
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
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
    var now by remember { mutableStateOf(Instant.now()) }
    LifecycleResumeEffect(account.id, connected) {
        now = Instant.now()
        if (connected && vm.driveAvailable) vm.recordConnectedBackupSeen(account)
        onPauseOrDispose { }
    }
    var deleteDrive by rememberSaveable { mutableStateOf(false) }
    var disconnect by rememberSaveable { mutableStateOf(false) }
    var driveOptions by rememberSaveable { mutableStateOf(false) }
    var fileOptions by rememberSaveable { mutableStateOf(false) }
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
        // BK-24: Google Drive first, with Back up now as the one primary action.
        item {
            SettingsSection("Google Drive", separated = false) {
                when {
                    !vm.driveAvailable -> Text("Google Drive backup needs Google Play services.", color = colors.muted)
                    connected -> {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .clickable(enabled = !state.busy, role = Role.Button, onClickLabel = "Disconnect Google Drive") {
                                    disconnect = true
                                }.padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(painterResource(AppIcons.check), null, Modifier.size(20.dp), tint = colors.accent)
                            Column(Modifier.weight(1f)) {
                                Text(account.email, style = MaterialTheme.typography.labelLarge, color = colors.ink)
                                Text("Connected", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                            }
                            Icon(painterResource(AppIcons.next), null, Modifier.size(20.dp), tint = colors.muted)
                        }
                        Text(drive?.lastTime?.let { time ->
                            "Last backup ${formatDriveTime(Instant.parse(time))} · ${Formatter.formatFileSize(context, drive?.lastSize ?: 0)}"
                        } ?: "No backups yet", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                        drive?.error?.let { Text(it, color = colors.warning) }
                        drive?.overdueSince(now)?.let { since ->
                            val date = since.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                            Text("No backup since $date", color = colors.warning, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (drive?.error == "Access was removed; connect again.") {
                            TextButton(onClick = { vm.connectDrive(account) }, enabled = !state.busy) { Text("Connect again") }
                        }
                        PrimaryButton(onClick = vm::backUpNow, modifier = Modifier.fillMaxWidth(), enabled = !state.busy) {
                            Text("Back up now")
                        }
                        TextButton(onClick = { driveOptions = true }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                            Text("More options")
                        }
                    }
                    disconnectPending -> {
                        Text(REVOKE_FAILED, color = colors.warning)
                        TextButton(onClick = { vm.disconnectDrive(account) }, enabled = !state.busy) { Text("Disconnect") }
                    }
                    else -> {
                        Text("Keep up to five backups in hidden storage in your Google account. Restore them here.",
                            color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                        PrimaryButton(onClick = { vm.connectDrive(account) }, modifier = Modifier.fillMaxWidth(),
                            enabled = !state.busy) { Text("Connect Google Drive") }
                    }
                }
            }
        }
        // BK-24: the file export and import sit one tap away.
        item {
            SettingsSection("Backup file") {
                Text("Save or restore a copy of your data as a file on this phone.", color = colors.muted,
                    style = MaterialTheme.typography.bodyMedium)
                SettingsRow("Export or import", onClick = { fileOptions = true }, enabled = !state.busy)
            }
        }
        if (state.busy) item { ActivityProgress(Modifier.padding(8.dp)) }
        state.message?.let { message -> item { Text(message, color = if (state.failed) colors.warning else colors.muted) } }
    }
    if (driveOptions) BackupSheet(onDismiss = { driveOptions = false }) {
        SheetRow("Restore from Drive", "Replace this phone's data with a Drive backup", enabled = canRestore) {
            driveOptions = false
            vm.listDriveBackups(account)
        }
        if (!canRestore) Text("Wait for the current chat or save to finish before restoring.", color = colors.muted,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 24.dp))
        SheetRow("Delete backups from Drive", "Remove Ahaarly's copies from your Drive", danger = true) {
            driveOptions = false
            deleteDrive = true
        }
    }
    if (fileOptions) BackupSheet(onDismiss = { fileOptions = false }) {
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Chats, saved foods, entries, and profile in one JSON file. Your API key stays on this device.",
                color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            PrimaryButton(onClick = { fileOptions = false; export.launch("ahaarly-backup-${LocalDate.now()}.json") },
                modifier = Modifier.fillMaxWidth()) { Text("Export backup") }
            OutlinedButton(onClick = {
                fileOptions = false
                import.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
            }, modifier = Modifier.fillMaxWidth(), enabled = canRestore) { Text("Import backup") }
            if (!canRestore) Text("Wait for the current chat or save to finish before restoring.", color = colors.muted,
                style = MaterialTheme.typography.bodySmall)
        }
    }
    if (disconnect) AlertDialog(
        onDismissRequest = { disconnect = false }, title = { Text("Disconnect Google Drive?") },
        text = { Text("Automatic backups stop for ${account.email}. Backups already in Drive stay there until you delete them.") },
        confirmButton = { TextButton(onClick = { disconnect = false; vm.disconnectDrive(account) }) {
            Text("Disconnect", color = colors.danger)
        } }, dismissButton = { TextButton(onClick = { disconnect = false }) { Text("Cancel") } },
    )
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
                    val missing = counts.missingLogEntries
                    if (missing > 0) {
                        Text(pluralStringResource(R.plurals.backup_missing_log_entries, missing, missing), color = colors.warning)
                    } else {
                        Text(stringResource(R.string.backup_all_log_entries_included))
                    }
                    Text(stringResource(R.string.backup_health_connect_preserved))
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
        if (!failed) ActivityProgress()
        else {
            Text("Couldn't finish restoring the backup.")
            PrimaryButton(retry) { Text("Retry restore") }
        }
    }
}

private fun formatDriveTime(time: Instant): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .format(time.atZone(ZoneId.systemDefault()))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackupSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalAhaarlyColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface, contentColor = colors.ink,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable
private fun SheetRow(title: String, detail: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge,
                color = when { !enabled -> colors.muted; danger -> colors.danger; else -> colors.ink })
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
    }
}
