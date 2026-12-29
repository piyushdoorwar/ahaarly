package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.export.FoodLogCsv
import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import com.piyushdoorwar.ahaarly.ui.components.FormSheet
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import com.piyushdoorwar.ahaarly.ui.components.rememberModalEntryFocus
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import com.piyushdoorwar.ahaarly.data.drive.BackupTransferProgress
import com.piyushdoorwar.ahaarly.data.drive.BackupTransferPhase
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import com.piyushdoorwar.ahaarly.ui.components.SaveTick
import android.app.Activity
import android.text.format.Formatter
import androidx.activity.result.IntentSenderRequest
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
import com.piyushdoorwar.ahaarly.data.drive.RestoreKind
import com.piyushdoorwar.ahaarly.data.drive.INCREMENTAL_BACKUP_ENABLED
import com.piyushdoorwar.ahaarly.data.drive.incrementalOverdueSince
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.delay
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.TooltipIconButton
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.components.AppNavigationRow
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun BackupScreen(
    vm: BackupViewModel, account: SignedInAccount, onBack: () -> Unit, canRestore: Boolean,
    exportContract: androidx.activity.result.contract.ActivityResultContract<String, android.net.Uri?> = ActivityResultContracts.CreateDocument("application/json"),
    onRestored: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val context = LocalContext.current
    val drive by vm.driveStatus.collectAsStateWithLifecycle(initialValue = null)
    val authorization by vm.authorization.collectAsStateWithLifecycle()
    val driveFiles by vm.files.collectAsStateWithLifecycle()
    val pending by vm.pendingChanges.collectAsStateWithLifecycle(initialValue = null)
    val uploading by vm.uploading.collectAsStateWithLifecycle()
    val transfer by vm.transferProgress.collectAsStateWithLifecycle()
    val backingUp = uploading || (state.busy && state.driveBackup)
    val connected = drive?.owner == account.id && drive?.error != REVOKE_FAILED
    val disconnectPending = drive?.owner == account.id && drive?.error == REVOKE_FAILED
    // LK-79: when a backup commits, the progress fills to the end, then the button returns with a
    // check that draws itself; the first completed backup also plays the confirm haptic (LK-63).
    val morph = rememberBackupMorph(backingUp, drive?.lastTime)
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Instant.now()
            delay(30_000)
        }
    }
    LifecycleResumeEffect(account.id, connected) {
        now = Instant.now()
        if (connected && vm.driveAvailable) vm.recordConnectedBackupSeen(account)
        onPauseOrDispose { }
    }
    val driveAction = state.driveAction?.takeIf { it.accountId == account.id }
    LaunchedEffect(account.id, state.busy) { vm.clearStaleDriveAction(account.id) }
    var driveOptions by rememberSaveable { mutableStateOf(false) }
    var fileOptions by rememberSaveable { mutableStateOf(false) }
    val driveOpener = remember(account.id) { FocusRequester() }
    val fileOpener = remember(account.id) { FocusRequester() }
    val restoreOpener = remember(account.id) { FocusRequester() }
    val undoOpener = remember(account.id) { FocusRequester() }
    val undoable by vm.undoable.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshUndo() }
    val exportOpener = remember(account.id) { FocusRequester() }
    val modalFocus = rememberModalFocusOwner()
    modalFocus.RestoreWhenClosed(driveOptions || fileOptions || driveAction != null || driveFiles != null ||
        state.counts != null || state.busy)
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
    val export = rememberLauncherForActivityResult(exportContract) { uri ->
        uri?.let(vm::export)
    }
    // BK-29: the chosen days wait here while the system picker is open.
    var spreadsheet by rememberSaveable { mutableStateOf(false) }
    var spreadsheetDays by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val exportFoodLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val days = spreadsheetDays?.map(LocalDate::parse)
        spreadsheetDays = null
        if (uri != null && days != null) vm.exportFoodLog(uri, days[0]..days[1])
    }
    val exportFirst = rememberLauncherForActivityResult(exportContract) { uri -> uri?.let(vm::exportBeforeRestore) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { modalFocus.capture(fileOpener, exportOpener); vm.inspect(it) }
    }
    val close = com.piyushdoorwar.ahaarly.ui.components.busyAwareBack(state.busy, com.piyushdoorwar.ahaarly.ui.components.WAIT_FOR_BACKUP) { vm.cancelImport(); onBack() }
    SettingsPage("Backup", close, groupSpacing = AhaarlySpacing.xl) {
        // BK-24: Google Drive first, with Back up now as the one primary action.
        item {
            SettingsStatusCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SettingsHeadingText("Google Drive", if (connected) account.email else null, Modifier.weight(1f))
                    if (connected) TooltipIconButton(AppIcons.more, "Google Drive options", tint = colors.muted, enabled = !state.busy && !backingUp, modifier = Modifier.focusRequester(driveOpener)) { modalFocus.capture(driveOpener, exportOpener); driveOptions = true }
                }
                when {
                    !vm.driveAvailable -> Text("Google Drive backup needs Google Play services.", color = colors.muted)
                    connected -> {
                        val current = drive
                        if (current != null && INCREMENTAL_BACKUP_ENABLED) {
                            val manualError = state.message?.takeIf {
                                state.driveBackup && state.failed && manualFailureStillCurrent(state.failedAt, current.lastTime)
                            }
                            val statusText = current.error ?: manualError ?: backupDriveSummary(current, pending, now)
                            // LK-79: the "last backed up" line cross-fades to the new time.
                            if (!backingUp && !morph.finishing) androidx.compose.animation.Crossfade(statusText,
                                animationSpec = com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.QUICK),
                                label = "Last backup") { text ->
                                Text(text,
                                    color = if (current.error != null || manualError != null) colors.warning else colors.muted,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            }
                            if (!backingUp && current.error == null) incrementalOverdueSince(pending?.oldest, now)?.let { since ->
                                val date = since.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                                Text("No backup since $date", color = colors.warning, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (current.error == "Drive is full.") Text("Free space in your Google Drive, then tap Back up now.", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                            if (current.error == "No connection. Try again.") Text("Changes stay on your phone until you reconnect.", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                        } else {
                            if (!backingUp) Text(current?.lastTime?.let { time ->
                                "Last backup ${formatDriveTime(Instant.parse(time))} · ${Formatter.formatFileSize(context, current.lastSize)}"
                            } ?: "Not backed up yet", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                            current?.error?.let { Text(it, color = colors.warning) }
                            current?.overdueSince(now)?.let { since ->
                                val date = since.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                                Text("No backup since $date", color = colors.warning, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        val accessRemoved = current?.error == "Access was removed; connect again."
                        if (!INCREMENTAL_BACKUP_ENABLED && state.driveBackup && state.failed && current?.error == null && !backingUp) {
                            state.message?.let { Text(it, color = colors.warning, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                        }
                        if (backingUp || morph.finishing) BackupProgressControl(transfer ?: BackupTransferProgress(BackupTransferPhase.PREPARING),
                            complete = morph.finishing)
                        else PrimaryButton(onClick = { if (accessRemoved) vm.connectDrive(account) else vm.backUpNow() },
                            modifier = Modifier.fillMaxWidth(), enabled = !state.busy) {
                            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
                                if (morph.tick != null) SaveTick(morph.tick, colors.onPrimary)
                                Text(if (accessRemoved) "Connect again" else "Back up now")
                            }
                        }
                        if (current != null && INCREMENTAL_BACKUP_ENABLED && !accessRemoved) {
                            SettingsInfoNote(BACKUP_NOTE)
                        }
                    }
                    disconnectPending -> {
                        Text(REVOKE_FAILED, color = colors.warning)
                        TextButton(onClick = { vm.openDriveAction(account, DriveDestructiveAction.DISCONNECT) }, enabled = !state.busy) { Text("Disconnect") }
                    }
                    else -> {
                        Text(if (INCREMENTAL_BACKUP_ENABLED) BACKUP_NOTE
                            else "Keep up to five backups in hidden storage in your Google account. Restore them here.",
                            color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                        PrimaryButton(onClick = { vm.connectDrive(account) }, modifier = Modifier.fillMaxWidth(),
                            enabled = !state.busy) { Text("Connect Google Drive") }
                    }
                }
            }
        }
        // BK-24: the file export and import sit one tap away.
        item {
            SettingsSection("Backup files", separated = false) {
                // Same rows as the preview: an icon and a one-line detail on each file action.
                if (connected) AppNavigationRow("Restore from Drive", onClick = {
                    modalFocus.capture(restoreOpener, exportOpener)
                    vm.listDriveBackups(account)
                }, detail = "Replace this phone's data with a Drive backup", icon = AppIcons.backup,
                    enabled = canRestore && !state.busy && !backingUp, modifier = Modifier.focusRequester(restoreOpener))
                AppNavigationRow("Export backup file", onClick = { export.launch("ahaarly-backup-${LocalDate.now()}.json") },
                    detail = "Save a copy of your data", icon = AppIcons.backup, enabled = !state.busy && !backingUp, modifier = Modifier.focusRequester(exportOpener))
                AppNavigationRow("Import backup file", onClick = { import.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                    detail = "Restore from a file", icon = AppIcons.backup, enabled = canRestore && !state.busy && !backingUp, modifier = Modifier.focusRequester(fileOpener))
                // BK-31: offered for 7 days after a restore.
                undoable?.let { made ->
                    AppNavigationRow("Undo last restore", onClick = { modalFocus.capture(undoOpener, exportOpener); vm.inspectUndo() },
                        detail = "Go back to your data from before ${restoreTime(made)}", icon = AppIcons.backup,
                        enabled = canRestore && !state.busy && !backingUp, modifier = Modifier.focusRequester(undoOpener))
                }
                if (!canRestore) Text("Wait for the current chat or save to finish before restoring.", color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (state.busy && !state.driveBackup && state.counts == null && driveAction == null) item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                ActivityProgress(Modifier.padding(AhaarlySpacing.s))
                Text(state.progress ?: "Working…", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        if (state.counts == null && !state.driveBackup) state.message?.let { message ->
            item { Text(message, color = if (state.failed) colors.warning else colors.muted,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        }
    }
    if (driveOptions) ActionSheet(onDismiss = { driveOptions = false }) {
        ActionSheetRow("Disconnect Google Drive", "Keep existing backup copies", danger = true) {
            driveOptions = false
            vm.openDriveAction(account, DriveDestructiveAction.DISCONNECT)
        }
        ActionSheetRow("Delete backups from Drive", "Remove Ahaarly's copies from your Drive", danger = true) {
            driveOptions = false
            vm.openDriveAction(account, DriveDestructiveAction.DELETE_BACKUPS)
        }
    }
    if (spreadsheet) FoodLogSpreadsheet(onDismiss = { spreadsheet = false }) { range ->
        spreadsheet = false
        vm.prepareFoodLog(range) { days ->
            spreadsheetDays = listOf(days.start.toString(), days.endInclusive.toString())
            exportFoodLog.launch(FoodLogCsv.fileName(days))
        }
    }
    if (fileOptions) BackupFileOptions(
        onSpreadsheet = { fileOptions = false; spreadsheet = true },
        canRestore = canRestore,
        onDismiss = { fileOptions = false },
        onExport = { fileOptions = false; export.launch("ahaarly-backup-${LocalDate.now()}.json") },
        onImport = {
            fileOptions = false
            import.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
        },
    )
    if (driveAction != null) AskDialog(
        onDismissRequest = vm::dismissDriveAction,
        title = { Text(driveAction.action.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                com.piyushdoorwar.ahaarly.ui.components.CoveredTapNotice()
                Text(when (driveAction.action) {
                    DriveDestructiveAction.DISCONNECT -> "Automatic backups stop for ${account.email}. Backups already in Drive stay there until you delete them."
                    DriveDestructiveAction.DELETE_BACKUPS -> "This permanently deletes Ahaarly's backup copies from Google Drive. It can't be undone. Your local data is unchanged. If Drive stays connected, the next backup starts again from this phone."
                })
                if (driveAction.busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    ActivityProgress()
                    Text(driveAction.action.progress, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                driveAction.error?.let {
                    Text(it, color = colors.warning, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.confirmDriveAction(account) }, enabled = !state.busy) {
                Text(if (driveAction.busy) driveAction.action.progress else if (driveAction.error != null) "Retry" else driveAction.action.confirmLabel,
                    color = colors.danger)
            }
        },
        dismissButton = { BackupDialogCancel(vm::dismissDriveAction, enabled = !state.busy) },
    )
    val restoreReason = restoreBlockReason(canRestore, state.busy)
    driveFiles?.let { files ->
        FormSheet(ownScroll = true, onDismissRequest = { if (!state.busy) vm.hideDriveBackups() }, title = { Text("Restore from Drive") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (state.busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        ActivityProgress()
                        Text(state.progress ?: "Reading backup…", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    if (!state.busy && state.failed) state.message?.let {
                        Text(it, color = colors.warning, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    if (!state.busy) restoreReason?.let {
                        Text(it, color = colors.muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    if (files.isEmpty()) Text("No Ahaarly backups found for this Google account.")
                    for (kind in listOf(RestoreKind.LATEST, RestoreKind.SNAPSHOT, RestoreKind.LEGACY)) {
                        val points = files.filter { it.kind == kind }
                        if (points.isNotEmpty()) Text(when (kind) {
                            RestoreKind.LATEST -> "Latest"
                            RestoreKind.SNAPSHOT -> "Restore points"
                            RestoreKind.LEGACY -> "Older full backups"
                        }, style = MaterialTheme.typography.titleSmall, color = colors.muted)
                        points.forEach { point ->
                            TextButton(onClick = { if (restoreReason == null) vm.inspectDrive(account, point) },
                                enabled = restoreReason == null,
                                modifier = Modifier.semantics { restoreReason?.let { stateDescription = it } }) {
                                Text(listOfNotNull(point.label, formatDriveTime(point.date),
                                    if (kind == RestoreKind.LEGACY) Formatter.formatFileSize(context, point.file.bytes) else null)
                                    .joinToString(" · "))
                            }
                        }
                    }
                }
            }, dismissButton = { BackupDialogCancel(vm::hideDriveBackups, enabled = !state.busy) })
    }
    state.counts?.let { counts ->
        AskDialog(onDismissRequest = { if (!state.busy) vm.cancelImport() }, title = { Text(if (state.undoing != null) "Undo last restore?" else "Replace local data?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    Text(stringResource(R.string.backup_counts,
                        pluralStringResource(R.plurals.backup_entries, counts.entries, counts.entries),
                        pluralStringResource(R.plurals.backup_days, counts.days, counts.days),
                        pluralStringResource(R.plurals.backup_saved_foods, counts.foods, counts.foods),
                        pluralStringResource(R.plurals.backup_chats, counts.chats, counts.chats)))
                    com.piyushdoorwar.ahaarly.ui.components.CoveredTapNotice()
                    Text(restoreQuestion(state, state.undoing?.let(::restoreTime)))
                    if (state.noUndo) Text(NO_UNDO, color = colors.warning, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    if (state.olderDrivePoint) Text("Later changes in Drive will stay there but this phone will not show them. Back up from this phone from now on?", color = colors.warning)
                    val missing = counts.missingLogEntries
                    if (missing > 0) {
                        Text(pluralStringResource(R.plurals.backup_missing_log_entries, missing, missing), color = colors.warning)
                    } else {
                        Text(stringResource(R.string.backup_all_log_entries_included))
                    }
                    Text(stringResource(R.string.backup_health_connect_preserved))
                    if (state.canExportFirst) TextButton({ exportFirst.launch("ahaarly-backup-${LocalDate.now()}.json") }, enabled = !state.busy) {
                        Text("Export current data first")
                    }
                    state.exportNote?.let { Text(it, color = if (state.exportFailed) colors.warning else colors.muted,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    if (state.busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        ActivityProgress()
                        Text(state.progress ?: "Restoring backup…", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    state.message?.let { Text(it, color = colors.warning, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    if (!state.busy) restoreReason?.let {
                        Text(it, color = colors.muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { if (restoreReason == null) vm.restore(onRestored) },
                    enabled = restoreReason == null,
                    modifier = Modifier.semantics { restoreReason?.let { stateDescription = it } }) {
                    Text(if (state.busy && !state.exportingFirst) "Restoring…" else if (state.failed) "Review and retry" else if (state.noUndo) "Go on without undo"
                        else if (state.undoing != null) "Undo restore" else "Replace and restore", color = colors.danger)
                }
            },
            dismissButton = { BackupDialogCancel(vm::cancelImport, enabled = !state.busy) })
    }
}

private fun restoreTime(at: Instant): String = at.atZone(ZoneId.systemDefault()).let {
    it.format(DateTimeFormatter.ofPattern("EEE, d MMM")) + ", " + it.toLocalTime().format(com.piyushdoorwar.ahaarly.ui.components.AppClock.format)
}

/** LK-21: stage keyboard focus on the safe, non-destructive action in the modal window. */
@Composable
internal fun BackupDialogCancel(onClick: () -> Unit, enabled: Boolean) {
    val modifier = if (enabled) Modifier.focusRequester(rememberModalEntryFocus()) else Modifier
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier) { Text("Cancel") }
}

@Composable
fun BackupRecoveryScreen(failed: Boolean, retry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(AhaarlySpacing.xl), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (!failed) {
            ActivityProgress()
            Text("Checking local data and finishing any pending restore…")
        } else {
            Text("Couldn't finish checking the restore. Your data may already have been replaced; retry recovery, not the backup import.")
            PrimaryButton(retry) { Text("Retry recovery") }
        }
    }
}

private fun formatDriveTime(time: Instant): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .format(time.atZone(ZoneId.systemDefault()))

/** LK-79: a backup that has just committed, seen as two short steps after the upload ends. */
internal class BackupMorph(val finishing: Boolean, val tick: Float?)

/** LK-79: true when the upload just ended with a new last-backup time, so the backup committed. */
internal fun backupCommitted(wasBackingUp: Boolean, backingUp: Boolean, before: String?, after: String?): Boolean =
    wasBackingUp && !backingUp && after != null && after != before

@Composable
private fun rememberBackupMorph(backingUp: Boolean, lastTime: String?): BackupMorph {
    val view = androidx.compose.ui.platform.LocalView.current
    val motion = com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled()
    // The new time can arrive a moment after the upload ends, so the started backup is remembered.
    var sawBackup by remember { mutableStateOf(backingUp) }
    var before by remember { mutableStateOf(lastTime) }
    var finishing by remember { mutableStateOf(false) }
    val tick = remember { androidx.compose.animation.core.Animatable(1f) }
    var ticking by remember { mutableStateOf(false) }
    LaunchedEffect(backingUp, lastTime) {
        if (backingUp) { sawBackup = true; return@LaunchedEffect }
        if (!sawBackup) { before = lastTime; return@LaunchedEffect }
        if (!backupCommitted(true, false, before, lastTime)) return@LaunchedEffect
        sawBackup = false
        val first = before == null
        before = lastTime
        if (first) view.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
        if (!motion) return@LaunchedEffect
        try {
            finishing = true
            delay(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SHEET.toLong())
            finishing = false
            ticking = true
            tick.snapTo(0f)
            tick.animateTo(1f, com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SHEET))
            delay(1_500)
        } finally {
            finishing = false
            ticking = false
        }
    }
    return BackupMorph(finishing, tick.value.takeIf { ticking })
}

/** BK-24a: replace the primary action with progress; no second status at the page bottom. */
@Composable
private fun BackupProgressControl(progress: BackupTransferProgress, complete: Boolean = false) {
    val colors = LocalAhaarlyColors.current
    val percent = if (complete) 100 else progress.percent
    val label = when (progress.phase) {
        BackupTransferPhase.PREPARING -> "Preparing backup…"
        BackupTransferPhase.TRANSFERRING -> "Backing up…"
        BackupTransferPhase.FINALIZING -> "Finalizing backup…"
        BackupTransferPhase.MAINTENANCE -> "Maintaining restore points…"
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
        .background(lerp(colors.primary, colors.scrim, 0.55f))
        .semantics {
            progressBarRangeInfo = if (percent == null) ProgressBarRangeInfo.Indeterminate
                else ProgressBarRangeInfo(percent.toFloat(), 0f..100f)
        }, contentAlignment = Alignment.Center) {
        // LK-79: the fill moves to its new share, and to the end when the backup commits.
        val fill by androidx.compose.animation.core.animateFloatAsState((percent ?: 0) / 100f,
            com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SHEET), label = "Backup fill")
        if (percent != null) Box(Modifier.matchParentSize()) {
            Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(colors.primary))
        }
        Row(Modifier.padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.m),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            ActivityProgress(Modifier.size(18.dp), colors.onPrimary)
            Text(if (percent == null) label else "$label $percent%", color = colors.onPrimary,
                style = MaterialTheme.typography.labelLarge)
        }
    }
}


/** BK-28 / UC-22: the one note on the Backup screen; nothing about AI credentials (UC-09). */
internal const val BACKUP_NOTE = "Changes back up automatically within minutes when online, on mobile data too after the " +
    "first backup. Up to five restore points are kept. Ahaarly adds no encryption to backups."

/** BK-28: the manual export says only what the file holds. */
internal const val BACKUP_FILE_NOTE = "Chats, saved foods, entries and profile in one JSON file."

/** PL-26: the same file action UI is exercised with a local export destination in smoke tests. */
@Composable
internal fun BackupFileOptions(canRestore: Boolean, onDismiss: () -> Unit,
    onExport: () -> Unit, onSpreadsheet: (() -> Unit)? = null, onImport: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    ActionSheet(onDismiss = onDismiss) {
        Column(Modifier.padding(horizontal = AhaarlySpacing.xl), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            Text(BACKUP_FILE_NOTE,
                color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            PrimaryButton(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Export backup") }
            OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth(), enabled = canRestore) { Text("Import backup") }
            if (!canRestore) Text("Wait for the current chat or save to finish before restoring.", color = colors.muted,
                style = MaterialTheme.typography.bodySmall)
            if (onSpreadsheet != null) OutlinedButton(onClick = onSpreadsheet, modifier = Modifier.fillMaxWidth()) { Text("Food log as a spreadsheet") }
        }
    }
}

/** BK-29 */
@Composable
private fun FoodLogSpreadsheet(onDismiss: () -> Unit, onPick: (FoodLogCsv.Range) -> Unit) =
    ActionSheet(onDismiss = onDismiss, title = "Food log as a spreadsheet") {
        Text(SPREADSHEET_NOTE, Modifier.padding(horizontal = AhaarlySpacing.l), color = LocalAhaarlyColors.current.muted,
            style = MaterialTheme.typography.bodyMedium)
        FoodLogCsv.Range.entries.forEach { range -> com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow(range.label) { onPick(range) } }
    }

internal const val SPREADSHEET_NOTE = "One row for each food and drink, for you or a dietitian to read. It can't be imported back, so it is not a backup."
