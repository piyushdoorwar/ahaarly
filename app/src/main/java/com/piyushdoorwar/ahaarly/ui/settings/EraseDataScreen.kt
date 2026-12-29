package com.piyushdoorwar.ahaarly.ui.settings

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.data.drive.REVOKE_FAILED
import com.piyushdoorwar.ahaarly.data.erase.PhoneEraser
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.ui.components.CoveredTapText
import com.piyushdoorwar.ahaarly.ui.components.busyAwareBack
import com.piyushdoorwar.ahaarly.ui.components.rememberCoveredTapGuard
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** ST-29: counts what is here, then hands over to [PhoneEraser]. */
class EraseViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val _counts = MutableStateFlow<EraseCounts?>(null)
    internal val counts = _counts.asStateFlow()
    private val _erasing = MutableStateFlow(false)
    val erasing = _erasing.asStateFlow()

    internal fun count() {
        viewModelScope.launch {
            _counts.value = withContext(Dispatchers.IO) {
                val dao = container.database.dayDao()
                runCatching {
                    EraseCounts(dao.loggedCount(), container.database.drinkDao().loggedIds().size, dao.conversations().first().size,
                        dao.foods().size, container.photos.keptCount(), dao.observeUnsynced().first().size)
                }.getOrNull()
            }
        }
    }

    internal fun erase(account: SignedInAccount) {
        if (_erasing.value) return
        _erasing.value = true
        // Outlives the page: once it starts, it finishes.
        container.launch {
            PhoneEraser.of(getApplication()).erase(listOf(
                { container.drive.disconnect(account) },
                { container.sessions.useSaved()?.let { container.authClient.logout(it) } },
            ))
        }
    }
}

@Composable
internal fun EraseDataScreen(
    vm: EraseViewModel, backup: BackupViewModel, account: SignedInAccount, replying: Boolean, saving: Boolean, buying: Boolean,
    exportContract: ActivityResultContract<String, Uri?>, onBack: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val counts by vm.counts.collectAsStateWithLifecycle()
    val erasing by vm.erasing.collectAsStateWithLifecycle()
    val backupState by backup.state.collectAsStateWithLifecycle()
    val uploading by backup.uploading.collectAsStateWithLifecycle()
    val drive by backup.driveStatus.collectAsStateWithLifecycle(initialValue = null)
    val pending by backup.pendingChanges.collectAsStateWithLifecycle(initialValue = null)
    val covered = rememberCoveredTapGuard()
    var ticked by remember { mutableStateOf(false) }
    val backingUp = uploading || backupState.busy
    val connected = drive?.owner == account.id && drive?.error != REVOKE_FAILED
    val reason = eraseBlockReason(replying, saving, backingUp, buying, ticked)
    val export = rememberLauncherForActivityResult(exportContract) { uri -> uri?.let(backup::export) }
    LaunchedEffect(Unit) { vm.count() }
    val back = busyAwareBack(erasing, "Erasing this phone's data. This can't be stopped.", onBack)
    SettingsPage("Erase data on this phone", back, groupSpacing = AhaarlySpacing.xl,
        fixed = if (covered) ({ CoveredTapText(true) }) else null,
        footer = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                if (!erasing && reason != null) Text(reason, color = colors.muted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                OutlinedButton(onClick = { vm.erase(account) }, enabled = reason == null && !erasing,
                    modifier = Modifier.fillMaxWidth().semantics { reason?.let { stateDescription = it } },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.danger, disabledContentColor = colors.muted)) {
                    if (erasing) ActivityProgress()
                    Text(if (erasing) "Erasing…" else "Erase data")
                }
            }
        }) {
        item {
            SettingsSection("What goes", separated = false) {
                Text(counts?.let { it.list.replaceFirstChar(Char::uppercase) + "." } ?: "Counting what is on this phone…",
                    style = MaterialTheme.typography.bodyMedium)
                counts?.unsaved?.let { Text(it, color = colors.warning, style = MaterialTheme.typography.bodyMedium) }
            }
        }
        item {
            SettingsSection("What stays", separated = false) { Text(ERASE_STAYS, style = MaterialTheme.typography.bodyMedium) }
        }
        item {
            SettingsSection("Last backup", separated = false) {
                val current = drive
                Text(if (connected && current != null) backupDriveSummary(current, pending, Instant.now())
                    else "Google Drive backup is off.", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                if (backingUp) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    ActivityProgress()
                    Text(backupState.progress ?: "Backing up to Drive…", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                } else TextButton(enabled = !erasing, onClick = {
                    if (connected) backup.backUpNow() else export.launch("ahaarly-backup-${LocalDate.now()}.json")
                }) { Text(if (connected) "Back up now" else "Export a file") }
                if (!backingUp) backupState.message?.let {
                    Text(it, color = if (backupState.failed) colors.warning else colors.muted,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        }
        item {
            Text("This phone is signed out and Ahaarly closes. Open it again to start as new.",
                color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
        item {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(ticked, enabled = !erasing, role = Role.Checkbox, onValueChange = { ticked = it }),
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = ticked, onCheckedChange = null, enabled = !erasing)
                Text(ERASE_TICK, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
