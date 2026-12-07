package com.piyushdoorwar.ahaarly.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalDate

@Composable
fun BackupScreen(vm: BackupViewModel, onBack: () -> Unit, canRestore: Boolean, onRestored: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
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
        if (state.busy) item { CircularProgressIndicator(modifier = Modifier.padding(8.dp)) }
        state.message?.let { message -> item { Text(message, color = if (state.failed) colors.warning else colors.muted) } }
    }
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
