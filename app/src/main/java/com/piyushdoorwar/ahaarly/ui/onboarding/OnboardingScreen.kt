package com.piyushdoorwar.ahaarly.ui.onboarding

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.core.onboarding.BackupResult
import com.piyushdoorwar.ahaarly.core.onboarding.OnboardingProgress
import com.piyushdoorwar.ahaarly.core.onboarding.OnboardingStep
import com.piyushdoorwar.ahaarly.core.onboarding.StepMark
import com.piyushdoorwar.ahaarly.core.onboarding.TermsGate
import com.piyushdoorwar.ahaarly.ui.components.AppMark
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.settings.BackupViewModel
import com.piyushdoorwar.ahaarly.ui.settings.SettingsViewModel
import com.piyushdoorwar.ahaarly.ui.settings.VoucherRedemptionScreen
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlinx.coroutines.delay

/** Shared frame: stepper on top, content in the middle, actions pinned at the bottom (ON-16). */
@Composable
private fun OnboardingFrame(
    states: List<Pair<OnboardingStep, com.piyushdoorwar.ahaarly.core.onboarding.StepState>>,
    announcement: String,
    actions: @Composable () -> Unit,
    topAction: (@Composable () -> Unit)? = null,
    scroll: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()
        .padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.l)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OnboardingStepper(states, announcement, Modifier.weight(1f))
            topAction?.invoke()
        }
        Spacer(Modifier.height(AhaarlySpacing.xl))
        // LK-86: at large text the step's content scrolls and the actions stay pinned. The Terms
        // step keeps its own reader scroll, so it passes scroll = false.
        Column(Modifier.weight(1f).fillMaxWidth().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), content = content)
        Column(Modifier.fillMaxWidth().widthIn(max = 420.dp).align(Alignment.CenterHorizontally).padding(top = AhaarlySpacing.s),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) { actions() }
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall,
    color = LocalAhaarlyColors.current.ink, modifier = Modifier.semantics { heading() })

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, color = LocalAhaarlyColors.current.ink)

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalAhaarlyColors.current.muted)

@Composable
private fun StatusLine(text: String, warning: Boolean = false) = Text(text, style = MaterialTheme.typography.bodyMedium,
    color = if (warning) LocalAhaarlyColors.current.warning else LocalAhaarlyColors.current.muted,
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })

@Composable
private fun Primary(label: String, enabled: Boolean = true, onClick: () -> Unit) =
    PrimaryButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(label) }

@Composable
private fun Skip(label: String, enabled: Boolean = true, onClick: () -> Unit) =
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(label) }

/** ON-04: step 1, shown by the sign-in gate before any account exists. Nothing is sent until Agree. */
@Composable
fun OnboardingTermsStep(
    gate: TermsGate,
    onRead: () -> Unit,
    onChecked: (Boolean) -> Unit,
    onAgree: () -> Unit,
    onDecline: () -> Unit,
    onOpenPrivacy: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val progress = remember { OnboardingProgress() }
    var leave by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = !gate.pending) { leave = true }
    OnboardingFrame(progress.stepStates(), progress.announcement(), scroll = false,
        actions = {
            Primary(gate.label, enabled = gate.agreeEnabled, onClick = onAgree)
            Skip("Not now", enabled = !gate.pending) { leave = true }
        }) {
        // UC-22 / ON-17: the heading, reader, scroll hint and tick only; the Terms say the rest.
        Heading("Before you start")
        TermsReader(onReachedEnd = onRead, modifier = Modifier.weight(1f).fillMaxWidth().heightIn(min = 160.dp))
        // LK-83: the whole row is the checkbox, read with its words.
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(gate.checked, enabled = gate.checkEnabled, role = Role.Checkbox, onValueChange = onChecked),
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = gate.checked, onCheckedChange = null, enabled = gate.checkEnabled)
            Text("I am 18 or older and I agree to the Terms of Service and Privacy Policy",
                style = MaterialTheme.typography.bodyMedium, color = colors.ink)
        }
        TextButton(onClick = onOpenPrivacy, enabled = !gate.pending) { Text("Privacy Policy", color = colors.accent) }
        // SEC-16: agreeing is one of the taps that can't be taken back.
        com.piyushdoorwar.ahaarly.ui.components.CoveredTapNotice()
        // ON-04: the line keeps its height with no text, so ticking moves nothing above or below it.
        Box {
            Text(TermsGate.TICK_REASON, Modifier.alpha(0f).clearAndSetSemantics {}, style = MaterialTheme.typography.bodyMedium)
            if (gate.reason.isNotEmpty()) StatusLine(gate.reason, warning = gate.error.isNotEmpty())
        }
    }
    if (leave && !gate.pending) AlertDialog(
        onDismissRequest = { leave = false },
        title = { Text("Leave setup?") },
        text = { Text("You'll be signed out. Nothing is saved until you agree to the Terms.") },
        confirmButton = { TextButton({ leave = false; onDecline() }) { Text("Leave", color = colors.danger) } },
        dismissButton = { TextButton({ leave = false }) { Text("Stay") } },
    )
}

/** Steps 2 to 6 (ON-05..ON-10), shown once the account exists and until the setup is finished. */
@Composable
fun OnboardingScreen(
    progress: OnboardingProgress,
    account: SignedInAccount,
    vm: OnboardingViewModel,
    settings: SettingsViewModel,
    backup: BackupViewModel,
    onSignOut: () -> Unit,
    onFinished: () -> Unit,
    onRestored: () -> Unit,
    onOpenTerms: () -> Unit,
    buyCredits: com.piyushdoorwar.ahaarly.ui.settings.BuyCreditsViewModel? = null,
    onOpenUrl: (String) -> Unit = {},
) {
    var voucher by rememberSaveable { mutableStateOf(false) }
    var buy by rememberSaveable { mutableStateOf(false) }
    if (buy && buyCredits != null) {
        // ON-08, BL-11: the Buy credits page; Back returns to this step and a grant ticks it like a redeem.
        com.piyushdoorwar.ahaarly.ui.settings.BuyCreditsScreen(
            settings, buyCredits,
            onBack = { buy = false },
            onOpenTerms = onOpenUrl,
            onRedeemVoucher = {
                settings.clearVoucherRedemption()
                buy = false
                voucher = true
            },
            onGranted = { vm.markCreditsAdded(byPurchase = true) },
        )
        return
    }
    if (voucher) {
        // ON-08: the real voucher page; Back returns to this step.
        BackHandler { voucher = false }
        VoucherRedemptionScreen(settings, onBack = { voucher = false }, onOpenTerms = onOpenTerms)
        val credits by settings.credits.collectAsStateWithLifecycle()
        val redemption by settings.voucherRedemption.collectAsStateWithLifecycle()
        LaunchedEffect(credits.summary?.balanceCredits) {
            if ((credits.summary?.balanceCredits ?: 0) > 0) vm.markCreditsRedeemed()
        }
        // BL-11: a voucher redeemed here sets the step's line, also after an earlier purchase.
        LaunchedEffect(redemption.receipt) {
            if (redemption.receipt != null) vm.markCreditsAdded(byPurchase = false)
        }
        return
    }
    BackHandler(enabled = progress.canGoBack()) { vm.back() }
    val signOutAction: (@Composable () -> Unit)? =
        if (progress.step in OnboardingStep.WELCOME..OnboardingStep.CREDITS) {
            {
                // ON-10: Sign out stays reachable from the overflow on steps 2 to 5.
                var more by remember { mutableStateOf(false) }
                Box {
                    com.piyushdoorwar.ahaarly.ui.components.HeaderIcon(AppIcons.more, "More") { more = true }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false },
                        containerColor = LocalAhaarlyColors.current.surfaceRaised) {
                        DropdownMenuItem(text = { Text("Sign out") }, onClick = { more = false; onSignOut() })
                    }
                }
            }
        } else null
    // LK-76: setup steps move on the shared X axis, forward to the right.
    com.piyushdoorwar.ahaarly.ui.components.AxisContent(progress.step,
        { from, to -> to.ordinal.compareTo(from.ordinal).takeIf { it != 0 } }) { step ->
    when (step) {
        OnboardingStep.TERMS, OnboardingStep.WELCOME -> OnboardingFrame(progress.stepStates(), progress.announcement(),
            actions = { Primary("Continue") { vm.advance(StepMark.DONE) } }, topAction = signOutAction) {
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), verticalAlignment = Alignment.CenterVertically) {
                AppMark(40.dp, filled = true)
                Heading("Welcome to Ahaarly")
            }
            Body("Log what you eat by chatting. Ahaarly turns it into entries with the nutrients Health Connect accepts.")
            // UC-22: the one onboarding instance of the estimates line (PL-Q5); no "what comes next".
            Body("Figures are estimates and are not medical advice.")
        }
        OnboardingStep.PERMISSIONS -> PermissionsStep(progress, account, vm, signOutAction)
        OnboardingStep.BACKUP -> BackupStep(progress, account, vm, backup, signOutAction, onRestored)
        OnboardingStep.CREDITS -> CreditsStep(progress, vm, settings, signOutAction,
            onBuy = { buy = true }.takeIf { buyCredits != null }) { waiting ->
            // HA-48: with a voucher waiting for this account, Redeem voucher opens the page for it.
            if (waiting != null) settings.selectWaitingVoucher(waiting) else settings.clearVoucherRedemption()
            voucher = true
        }
        OnboardingStep.DONE -> {
            BackHandler { onFinished() }
            // LK-63: the end of setup is one of the five moments: the confirm haptic and, once on this
            // phone, the small celebration (LK-80, LK-82).
            val haptics = com.piyushdoorwar.ahaarly.ui.components.rememberCommitHaptics()
            val moments = com.piyushdoorwar.ahaarly.ui.components.rememberFirstMoments()
            var celebrate by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                celebrate = moments.claim("end_of_setup")
                if (celebrate) haptics.confirm()
            }
            OnboardingFrame(progress.stepStates(), progress.announcement(),
                actions = { Primary("Start logging") { vm.finish(); onFinished() } }) {
                Box(Modifier.fillMaxWidth()) {
                    Heading("You're all set")
                    com.piyushdoorwar.ahaarly.ui.components.Celebration(celebrate, Modifier.matchParentSize())
                }
                progress.doneSummary(vm.healthAvailable()).forEach { line ->
                    InfoRow(AppIcons.check.takeIf { line.on } ?: AppIcons.info, line.label, line.text, if (line.on) "On" else "Off", null)
                }
            }
        }
    }
    }
}

@Composable
internal fun InfoRow(icon: Int, title: String, detail: String, label: String, onClick: (() -> Unit)?, clickLabel: String? = null) {
    val colors = LocalAhaarlyColors.current
    val shape = MaterialTheme.shapes.large
    val base = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    val border = androidx.compose.foundation.BorderStroke(1.dp, colors.border)
    val body: @Composable () -> Unit = {
        Row(Modifier.padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.s),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            // LK-59: a plain ink glyph, no tile.
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Image(painterResource(icon), null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(colors.ink))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
            Text(label, style = MaterialTheme.typography.labelMedium,
                color = if (label == "Allowed" || label == "On") colors.accent else colors.muted)
        }
    }
    // LK-87: a row that only informs is one grouped item, not a disabled button; a row that
    // acts says what it does.
    if (onClick != null) {
        val act: () -> Unit = onClick
        Surface(onClick = act, shape = shape, color = colors.surface, border = border,
            modifier = base.semantics(mergeDescendants = true) { if (clickLabel != null) this.onClick(label = clickLabel, action = { act(); true }) }) { body() }
    } else {
        Surface(shape = shape, color = colors.surface, border = border,
            modifier = base.semantics(mergeDescendants = true) { }) { body() }
    }
}


@Composable
internal fun PermissionsStep(progress: OnboardingProgress, account: SignedInAccount, vm: OnboardingViewModel,
    topAction: (@Composable () -> Unit)?) {
    val healthAvailable = remember { vm.healthAvailable() }
    val asking by vm.asking.collectAsStateWithLifecycle()
    val action = progress.permissionAction(healthAvailable)
    val busy = asking != null
    OnboardingFrame(progress.stepStates(), progress.announcement(), topAction = topAction,
        actions = {
            Primary(action.label, enabled = !busy) {
                if (action.queue.isEmpty()) vm.advance(if (progress.anyPermissionAllowed()) StepMark.DONE else StepMark.SKIPPED)
                else vm.allowAll()
            }
            if (action.queue.isNotEmpty()) Skip("Skip for now", enabled = !busy) { vm.advance(StepMark.SKIPPED) }
        }) {
        Heading("Allow what Ahaarly needs")
        // ON-16, LK-86: the frame scrolls the rows; a second scroll here would crash.
        PermissionRows(progress, account.id, vm)
    }
}

@Composable
private fun BackupStep(progress: OnboardingProgress, account: SignedInAccount, vm: OnboardingViewModel,
    backup: BackupViewModel, topAction: (@Composable () -> Unit)?, onRestored: () -> Unit) {
    val drive by backup.driveStatus.collectAsStateWithLifecycle(initialValue = null)
    val state by backup.state.collectAsStateWithLifecycle()
    val files by backup.files.collectAsStateWithLifecycle()
    val authorization by backup.authorization.collectAsStateWithLifecycle()
    val connected = drive?.owner == account.id
    var latest by remember { mutableStateOf<com.piyushdoorwar.ahaarly.data.drive.DriveRestorePoint?>(null) }
    var checked by rememberSaveable { mutableStateOf(false) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        backup.finishDriveConnection(result.data.takeIf { result.resultCode == Activity.RESULT_OK })
    }
    LaunchedEffect(authorization) {
        authorization?.let { pending ->
            backup.authorizationStarted()
            try { consent.launch(IntentSenderRequest.Builder(pending.intentSender).build()) }
            catch (_: Exception) { backup.finishDriveConnection(null) }
        }
    }
    // ON-07: once Drive is connected, look for an existing backup and offer Restore or Start fresh.
    LaunchedEffect(connected) {
        if (connected && progress.backup == BackupResult.NOT_ASKED && !checked) {
            checked = true
            backup.listDriveBackups(account)
        }
    }
    LaunchedEffect(files) {
        val list = files ?: return@LaunchedEffect
        if (list.isEmpty()) { backup.hideDriveBackups(); vm.markBackup(BackupResult.ON) }
        else latest = list.first()
    }
    val on = progress.backup == BackupResult.ON || progress.backup == BackupResult.RESTORED
    val found = latest != null && !on
    val counts = state.counts
    val exportFirst = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let(backup::exportBeforeRestore)
    }
    OnboardingFrame(progress.stepStates(), progress.announcement(), topAction = topAction,
        actions = {
            when {
                counts != null -> {
                    Primary(if (state.noUndo) "Go on without undo" else "Replace with this backup", enabled = !state.busy) {
                        backup.restore { vm.markBackup(BackupResult.RESTORED); onRestored() }
                    }
                    // BK-30: setup can be run again on a phone that already has data.
                    if (state.canExportFirst) Skip("Export current data first", enabled = !state.busy) {
                        exportFirst.launch("ahaarly-backup-${java.time.LocalDate.now()}.json")
                    }
                    Skip("Cancel", enabled = !state.busy) { backup.cancelImport() }
                }
                found -> {
                    Primary("Restore it", enabled = !state.busy) { latest?.let { backup.inspectDrive(account, it) } }
                    Skip("Start fresh", enabled = !state.busy) { latest = null; backup.hideDriveBackups(); vm.markBackup(BackupResult.ON) }
                }
                on -> Primary("Continue") { vm.advance(StepMark.DONE) }
                else -> {
                    Primary(if (state.busy) "Connecting…" else if (state.failed) "Retry" else "Back up to Google Drive",
                        enabled = !state.busy && backup.driveAvailable) {
                        // ON-07: already connected means only the backup check failed, so Retry repeats that.
                        if (connected) backup.listDriveBackups(account) else backup.connectDrive(account)
                    }
                    Skip("Not now", enabled = !state.busy) { vm.advance(StepMark.SKIPPED) }
                }
            }
        }) {
        Heading("Back up to your Google Drive")
        Body("Ahaarly can keep a copy of your food log, chats and photos in your own Google Drive. Nothing goes to the Ahaarly server.")
        if (!backup.driveAvailable) StatusLine("Google Drive backup needs Google Play services.")
        if (counts != null) {
            InfoRow(AppIcons.backup, "Backup found",
                "${counts.entries} entries, ${counts.days} days, ${counts.foods} saved foods, ${counts.chats} chats", "", null)
            Hint(com.piyushdoorwar.ahaarly.ui.settings.restoreQuestion(state, null))
            if (state.noUndo) StatusLine(com.piyushdoorwar.ahaarly.ui.settings.NO_UNDO, warning = true)
        } else if (found) {
            InfoRow(AppIcons.backup, "Backup found", "Restore it to this phone, or start fresh. " +
                "Starting fresh keeps the backup in Drive.", "", null)
        }
        if (on) StatusLine(if (progress.backup == BackupResult.RESTORED) "Backup restored and turned on." else "Backup is on.")
        state.progress?.let { StatusLine(it) }
        state.exportNote?.let { StatusLine(it, warning = state.exportFailed) }
        state.message?.takeIf { state.failed }?.let { StatusLine(it, warning = true) }
    }
}

@Composable
private fun CreditsStep(progress: OnboardingProgress, vm: OnboardingViewModel, settings: SettingsViewModel,
    topAction: (@Composable () -> Unit)?, onBuy: (() -> Unit)? = null,
    onRedeem: (com.piyushdoorwar.ahaarly.core.credits.WaitingVoucher?) -> Unit) {
    val credits by settings.credits.collectAsStateWithLifecycle()
    // BL-11: Buy credits only in the Play build and only while the latest summary offers packs.
    val buyOffered = onBuy != null && settings.billingSupported && com.piyushdoorwar.ahaarly.core.billing.PlayBillingConfig
        .fromPlayBilling(credits.summary?.playBilling) is com.piyushdoorwar.ahaarly.core.billing.PlayBillingConfig.Available
    var gaveUp by rememberSaveable { mutableStateOf(false) }
    // ON-08: ask for the account and credits sync once, and stop waiting after 10 seconds without an error screen.
    LaunchedEffect(Unit) {
        settings.refreshCredits(force = true)
        delay(OnboardingProgress.CREDITS_WAIT_MS)
        gaveUp = true
    }
    val loaded = credits.summary != null
    // ON-14: an account that already has credits is not told at Done that there are none.
    LaunchedEffect(credits.summary?.balanceCredits) {
        if ((credits.summary?.balanceCredits ?: 0) > 0) vm.markCreditsAvailable()
    }
    val waiting = credits.summary?.waitingVouchers?.firstOrNull()?.takeIf { !progress.creditsRedeemed }
    val added = progress.creditsAddedLine
    val text = when {
        added != null -> added
        waiting != null -> "A voucher for ${waiting.credits} credits is waiting for you."
        loaded -> if ((credits.summary?.balanceCredits ?: 0) > 0) "You have credits." else "You have no credits yet."
        gaveUp || credits.error != null -> OnboardingProgress.CREDITS_UNAVAILABLE
        else -> "Checking your credits…"
    }
    OnboardingFrame(progress.stepStates(), progress.announcement(), topAction = topAction,
        actions = {
            val hasCredits = (credits.summary?.balanceCredits ?: 0) > 0
            if (progress.creditsRedeemed) Primary("Continue") { vm.advance(StepMark.DONE) }
            else if (hasCredits) {
                // LK-93: credits already on the account; going on is done, not skipped.
                Primary("Continue") { vm.advance(StepMark.DONE) }
                androidx.compose.material3.OutlinedButton(onClick = { onRedeem(waiting) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Redeem voucher") }
            } else {
                Primary("Redeem voucher") { onRedeem(waiting) }
                if (buyOffered && onBuy != null) {
                    androidx.compose.material3.OutlinedButton(onClick = onBuy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Buy credits") }
                }
                Skip("Skip") { vm.advance(StepMark.SKIPPED) }
            }
        }) {
        Heading("AI credits")
        Body("Estimates from chat use credits. Logging by hand, My Foods and barcode lookups work without them.")
        StatusLine(text)
    }
}
