package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.ui.components.keepsMessageAbove
import com.piyushdoorwar.ahaarly.core.look.WindowShape
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.ModelTier
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import com.piyushdoorwar.ahaarly.ui.components.AppNavigationRow
import com.piyushdoorwar.ahaarly.ui.components.edgeBounce
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.PinnedPageBar
import com.piyushdoorwar.ahaarly.ui.components.pageBand
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.components.rememberModalEntryFocus
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.ui.auth.DeletionRequestFeedback
import com.piyushdoorwar.ahaarly.ui.auth.SignOutEverywhereFeedback
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.UsageRow
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.SelectField
import com.piyushdoorwar.ahaarly.ui.components.SwitchRow
import com.piyushdoorwar.ahaarly.ui.components.TooltipIconButton
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun SettingsScreen(
    vm: SettingsViewModel, updates: UpdateViewModel,
    signingOut: Boolean,
    deletionRequest: DeletionRequestFeedback, onOpenDeletion: () -> Unit,
    onRequestDeletion: () -> Unit, onDismissDeletion: () -> Unit,
    email: String, everywhere: SignOutEverywhereFeedback, onOpenEverywhere: () -> Unit,
    onSignOutEverywhere: () -> Unit, onDismissEverywhere: () -> Unit,
    onErase: () -> Unit,
    onBack: () -> Unit,
    onCredits: () -> Unit, onHealthConnect: () -> Unit, onPermissions: () -> Unit, onBackup: () -> Unit,
    onPrivacy: () -> Unit, onTerms: () -> Unit, onUsage: () -> Unit, openIntent: (Intent) -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val credits by vm.credits.collectAsStateWithLifecycle()
    val preferences by vm.preferenceWrites.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val accountActionBusy = signingOut || deletionRequest.busy || everywhere.busy
    val deletionOpener = remember { FocusRequester() }
    val deletionFocus = rememberModalFocusOwner()
    deletionFocus.RestoreWhenClosed(deletionRequest.dialogOpen || deletionRequest.busy)
    val everywhereOpener = remember { FocusRequester() }
    val everywhereFocus = rememberModalFocusOwner()
    everywhereFocus.RestoreWhenClosed(everywhere.dialogOpen)
    SettingsPage("Settings", onBack, band = "Manage your app and connections") {
        item {
            Column(Modifier.fillMaxWidth().padding(top = AhaarlySpacing.m),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xl)) {
                SettingsSection("Connections", separated = false) {
                    AppNavigationRow(
                        "Credits",
                        onCredits,
                        // HA-48: a voucher assigned to this account is named here until it is redeemed.
                        credits.summary?.waitingVouchers?.takeIf { it.isNotEmpty() }?.let { com.piyushdoorwar.ahaarly.core.credits.waitingVouchersLine(it.size) }
                            ?: credits.summary?.let { "${it.balanceCredits} credits" } ?: credits.error ?: "Credits",
                        icon = AppIcons.dashboard,
                    )
                    AppNavigationRow("Health Connect", onHealthConnect, "What Ahaarly reads and writes", icon = AppIcons.link)
                    AppNavigationRow("Permissions", onPermissions, "Health Connect, camera and microphone", icon = AppIcons.privacy)
                    AppNavigationRow("Backup", onBackup, "Google Drive and backup files", icon = AppIcons.backup)
                    AppNavigationRow("Usage", onUsage, "AI requests and credits used", icon = AppIcons.dashboard)
                }
            }
        }
        settings?.let { value ->
            // DX-40: applies at once, to the whole app.
            item {
                SettingsControlCard("Theme") {
                    com.piyushdoorwar.ahaarly.ui.components.SegmentedControl(com.piyushdoorwar.ahaarly.core.look.ThemeChoice.entries, value.theme, vm::setTheme, { it.label },
                        role = androidx.compose.ui.semantics.Role.RadioButton, enabled = preferences.canEdit(SettingsPreference.THEME))
                    PreferenceFeedbackRow(preferences, SettingsPreference.THEME, vm::retryPreference)
                }
            }
            item {
                SettingsControlCard("Photos") {
                    val options = PhotoPolicy.retentionOptions.map { days ->
                        days to if (days == PhotoPolicy.KEEP_FOREVER) "Keep forever" else "$days days"
                    }
                    SelectField("Keep photos", value.photoDays, options,
                        enabled = preferences.canEdit(SettingsPreference.PHOTO_RETENTION), onSelect = vm::setPhotoDays)
                    PreferenceFeedbackRow(preferences, SettingsPreference.PHOTO_RETENTION, vm::retryPreference)
                }
            }
            item {
                SettingsControlCard("Packaged foods") {
                    SwitchRow("Save packaged foods to My Foods", value.savePackagedFoods, vm::setSavePackagedFoods,
                        description = "Save complete packaged products when you confirm a food log. When off, you can save them from the receipt.",
                        enabled = preferences.canEdit(SettingsPreference.PACKAGED_FOODS))
                    PreferenceFeedbackRow(preferences, SettingsPreference.PACKAGED_FOODS, vm::retryPreference)
                    if (com.piyushdoorwar.ahaarly.BuildConfig.LABEL_INSIGHTS_AVAILABLE) {
                    SwitchRow("Show label insights", value.showLabelInsights, vm::setShowLabelInsights,
                        description = "Show experimental nutrient labels for packaged foods. Changes only what you see.",
                        enabled = preferences.canEdit(SettingsPreference.LABEL_INSIGHTS))
                    PreferenceFeedbackRow(preferences, SettingsPreference.LABEL_INSIGHTS, vm::retryPreference)
                    }
                }
            }
            item {
                SettingsSection("Data sharing") {
                    SwitchRow("Share new products with Ahaarly", value.shareCatalogProducts, vm::setShareCatalogProducts,
                        description = "When you photograph or scan a packaged food Ahaarly does not know yet, its barcode, name, brand, pack size and label nutrition are sent for review. Never your photos or what you ate.",
                        enabled = preferences.canEdit(SettingsPreference.CATALOG_SHARING))
                    PreferenceFeedbackRow(preferences, SettingsPreference.CATALOG_SHARING, vm::retryPreference)
                    SwitchRow("Diagnostics and usage", value.diagnosticsEnabled, vm::setDiagnosticsEnabled,
                        description = "Send anonymous feature usage counts and crash reports to Ahaarly. Never includes food logs, chats, photos, or API keys.",
                        enabled = preferences.canEdit(SettingsPreference.DIAGNOSTICS))
                    PreferenceFeedbackRow(preferences, SettingsPreference.DIAGNOSTICS, vm::retryPreference)
                    // ST-27 / SEC-03: one row in Data sharing, not a new group.
                    SwitchRow("Hide app preview in recent apps", value.hideRecentsPreview, vm::setHideRecentsPreview,
                        description = "Shows a blank card instead of your food and health data. Screenshots still work.",
                        enabled = preferences.canEdit(SettingsPreference.RECENTS_PREVIEW))
                    PreferenceFeedbackRow(preferences, SettingsPreference.RECENTS_PREVIEW, vm::retryPreference)
                    AppLockRows(value, vm, preferences)
                }
            }
        }
        item {
            SettingsControlCard("About") {
                AppUpdates(updates, openIntent)
                SettingsRow("Source code and licence", onClick = {
                    openIntent(Intent(Intent.ACTION_VIEW, "https://github.com/piyushdoorwar/ahaarly".toUri()))
                })
            }
        }
        // ST-25: Legal sits directly above Account management, after the preference groups and About.
        item {
            Column(Modifier.fillMaxWidth()) {
                SettingsSection("Legal", separated = false) {
                    AppNavigationRow("Privacy Policy", onPrivacy, "How Ahaarly handles your data", icon = AppIcons.privacy)
                    AppNavigationRow("Terms of Service", onTerms, "Eligibility and conditions of use", icon = AppIcons.info)
                }
            }
        }
        item {
            SettingsControlCard("Account management") {
                // GA-13: for a lost phone, so it needs no other phone and asks once.
                SettingsRow("Sign out on all phones", detail = "Use this if you lost a phone.", enabled = !accountActionBusy,
                    modifier = Modifier.focusRequester(everywhereOpener),
                    onClick = { everywhereFocus.capture(everywhereOpener); onOpenEverywhere() })
                // ST-29: a page, not a dialog; it says what goes and what stays first.
                SettingsRow("Erase data on this phone", detail = "Before you sell, share or return this phone.",
                    enabled = !accountActionBusy, onClick = onErase)
                Text("Request removal of your Ahaarly account. Data on this phone and in Google Drive remains under your control.",
                    color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { deletionFocus.capture(deletionOpener); onOpenDeletion() }, enabled = !accountActionBusy,
                    modifier = Modifier.focusRequester(deletionOpener),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.danger, disabledContentColor = colors.muted)) {
                    Text(if (deletionRequest.busy) "Submitting request…" else "Request account deletion")
                }
            }
        }
    }
    if (deletionRequest.dialogOpen) AccountDeletionDialog(deletionRequest, accountActionBusy, onRequestDeletion, onDismissDeletion)
    if (everywhere.dialogOpen) SignOutEverywhereDialog(email, everywhere, onSignOutEverywhere, onDismissEverywhere)
}

/** GA-13: the consequences by name, then one confirmation; a failure stays here with Retry. */
@Composable
internal fun SignOutEverywhereDialog(email: String, state: SignOutEverywhereFeedback, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sign out on all phones?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Text("Every phone signed in to $email is signed out, including this one. A phone that is offline is signed out when it next goes online. Food logs stay on each phone.")
                if (state.busy) Text("Signing out…", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                state.error?.let { Text(it, color = colors.warning, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !state.busy) {
                Text(if (state.error != null) "Retry" else "Sign out everywhere", color = colors.danger)
            }
        },
        dismissButton = {
            val modifier = if (state.busy) Modifier else Modifier.focusRequester(rememberModalEntryFocus())
            TextButton(onClick = onDismiss, enabled = !state.busy, modifier = modifier) { Text("Cancel") }
        },
    )
}

/** GA-06 / LK-21: keyboard entry is the safe action; dismissal never signs out. */
@Composable
internal fun SignOutDialog(onConfirm: () -> Unit, onCancel: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Sign out of Ahaarly?") },
        text = {
            Text("Your food log, chats, and saved foods stay on this phone. Sign in with Google again anytime to continue using Ahaarly.")
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Sign out", color = colors.danger) } },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.focusRequester(rememberModalEntryFocus())) {
                Text("Cancel")
            }
        },
    )
}


/** GA-L2a / LK-21: stage safe keyboard focus without changing the account request contract. */
@Composable
internal fun AccountDeletionDialog(
    deletionRequest: DeletionRequestFeedback, accountActionBusy: Boolean,
    onRequestDeletion: () -> Unit, onDismissDeletion: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    AlertDialog(
        onDismissRequest = onDismissDeletion,
        title = { Text("Request account deletion?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                com.piyushdoorwar.ahaarly.ui.components.CoveredTapNotice()
                Text("Ahaarly will suspend access while an operator reviews your request. Your data on this phone and in your Google Drive remains under your control. You may cancel before deletion is completed.")
                if (deletionRequest.busy) Text("Submitting request…",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                deletionRequest.error?.let {
                    Text(it, color = colors.warning,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRequestDeletion, enabled = !accountActionBusy) {
                Text(when {
                    deletionRequest.busy -> "Submitting…"
                    deletionRequest.error != null -> "Retry"
                    else -> "Request deletion"
                }, color = colors.danger)
            }
        },
        dismissButton = {
            val enabled = !deletionRequest.busy
            val modifier = if (enabled) Modifier.focusRequester(rememberModalEntryFocus()) else Modifier
            TextButton(onClick = onDismissDeletion, enabled = enabled, modifier = modifier) { Text("Cancel") }
        },
    )
}

@Composable
internal fun PreferenceFeedbackRow(state: PreferenceWriteFeedback, key: PreferenceKey, retry: (PreferenceKey) -> Unit) {
    val colors = LocalAhaarlyColors.current
    if (state.active == key) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            ActivityProgress(Modifier.size(18.dp))
            Text("Saving…", color = colors.muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    } else state.failures[key]?.let { failure ->
        Text(failure.message, color = colors.warning, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        TextButton(onClick = { retry(key) }, enabled = state.active == null) { Text("Retry") }
    }
}

@Composable
internal fun SettingsPage(
    title: String, onBack: (() -> Unit)?, band: String? = null,
    footer: (@Composable () -> Unit)? = null, groupSpacing: Dp = AhaarlySpacing.m,
    backModifier: Modifier = Modifier, actions: @Composable () -> Unit = {},
    /** MP-60: content that stays fixed under the header while the list below it scrolls. NV-17: where the
     *  page has no room for both, it scrolls with the list, so the footer is always in reach. */
    fixed: (@Composable () -> Unit)? = null, items: LazyListScope.() -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    var pageHeight by remember { mutableIntStateOf(0) }
    val fixedScrolls = fixed != null && with(LocalDensity.current) {
        WindowShape.fixedPartScrolls(pageHeight.toDp().value, fontScale)
    }
    // NB-10: TalkBack names the page on arrival, and the row that opened a page gets focus back.
    androidx.compose.runtime.CompositionLocalProvider(com.piyushdoorwar.ahaarly.ui.components.LocalPageReturn provides
        (com.piyushdoorwar.ahaarly.ui.components.LocalPageReturn.current ?: com.piyushdoorwar.ahaarly.ui.components.rememberPageReturn())) {
    Column(Modifier.fillMaxSize().background(colors.background).semantics { paneTitle = title }.safeDrawingPadding()
        .then(if (footer != null) Modifier.imePadding() else Modifier)
        .onSizeChanged { pageHeight = it.height },
        horizontalAlignment = Alignment.CenterHorizontally) {
        val list = rememberLazyListState()
        if (band == null) {
            if (onBack == null) {
                // NV-16: a tab's own screen (Meal plan, Profile overview) shares Chat's header: a reserved
                // 48dp slot on each side and the title centred, so the title never moves with an icon.
                Row(
                    Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.size(48.dp))
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    Row(Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp), horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically) { actions() }
                }
            } else Row(
                Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderIcon(AppIcons.back, "Back", backModifier, onClick = onBack)
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                actions()
            }
            HorizontalDivider(color = colors.border)
        }
        if (fixed != null && !fixedScrolls) Column(
            Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth()
                .padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
        ) { fixed() }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().edgeBounce(), state = list,
                contentPadding = if (band == null) PaddingValues(AhaarlySpacing.l) else PaddingValues(start = AhaarlySpacing.l, end = AhaarlySpacing.l, bottom = AhaarlySpacing.xl),
                verticalArrangement = Arrangement.spacedBy(groupSpacing),
            ) {
                if (band != null) pageBand(title, band, onBack, actions)
                if (fixed != null && fixedScrolls) item(key = "fixed") {
                    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) { fixed() }
                }
                items()
            }
            if (band != null) PinnedPageBar(title, list, onBack, modifier = Modifier.align(Alignment.TopCenter), actions = actions)
        }
        if (footer != null) Column(
            Modifier.keepsMessageAbove().widthIn(max = ScreenContentWidth).fillMaxWidth().background(colors.background)
                .padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
        ) { footer() }
    }
    }
}

@Composable
private fun SettingsControlCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    SettingsSection(title, content = content)
}

@Composable
internal fun SettingsSection(
    title: String,
    separated: Boolean = true,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = if (separated) AhaarlySpacing.m else 0.dp),
        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            action?.invoke()
        }
        content()
    }
}

@Composable
internal fun SettingsRow(
    title: String,
    onClick: () -> Unit,
    detail: String? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) = AppNavigationRow(title, onClick, detail, enabled = enabled, modifier = modifier)

/** SEC-13: Android's own prompt checks the lock; turning it off needs that prompt too. */
@Composable
private fun AppLockRows(value: com.piyushdoorwar.ahaarly.data.prefs.Settings, vm: SettingsViewModel, preferences: PreferenceWriteFeedback) {
    val activity = androidx.activity.compose.LocalActivity.current
    val enabled = preferences.canEdit(SettingsPreference.APP_LOCK)
    var noScreenLock by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    SwitchRow("Lock Ahaarly", value.appLock, { on ->
        noScreenLock = on && !vm.appLock.secured()
        if (!on) activity?.let { vm.appLock.ask(it, "Turn off app lock") { vm.setAppLock(false) } }
        else if (!noScreenLock) vm.setAppLock(true)
    }, description = "Ask for your fingerprint, face or screen lock to open the app. Android checks it; Ahaarly never sees it.", enabled = enabled)
    if (noScreenLock) Text("Set a screen lock on your phone first.",
        Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        color = LocalAhaarlyColors.current.warning, style = MaterialTheme.typography.bodySmall)
    if (value.appLock) {
        Text("Ask again after", style = MaterialTheme.typography.labelLarge, color = LocalAhaarlyColors.current.body)
        com.piyushdoorwar.ahaarly.ui.components.SegmentedControl(com.piyushdoorwar.ahaarly.core.privacy.LockAfter.entries, value.lockAfter,
            vm::setLockAfter, { it.label }, role = androidx.compose.ui.semantics.Role.RadioButton, enabled = enabled)
    }
    PreferenceFeedbackRow(preferences, SettingsPreference.APP_LOCK, vm::retryPreference)
}
