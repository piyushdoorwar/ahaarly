package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.ModelTier
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalConfiguration
import com.piyushdoorwar.ahaarly.ui.components.IconTile
import com.piyushdoorwar.ahaarly.ui.components.InteractiveCard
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
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import com.piyushdoorwar.ahaarly.core.auth.AiSetupPolicy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.ui.auth.DeletionRequestFeedback
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.UsageRow
import com.piyushdoorwar.ahaarly.ui.components.ActivityProgress
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.SelectField
import com.piyushdoorwar.ahaarly.ui.components.TooltipIconButton
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateUiState
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun SettingsScreen(
    vm: SettingsViewModel, updates: UpdateViewModel,
    account: SignedInAccount, signingOut: Boolean, onSignOut: () -> Unit,
    deletionRequest: DeletionRequestFeedback, onOpenDeletion: () -> Unit,
    onRequestDeletion: () -> Unit, onDismissDeletion: () -> Unit,
    onBack: () -> Unit,
    onAiSetup: () -> Unit, onHealthConnect: () -> Unit, onBackup: () -> Unit,
    onPrivacy: () -> Unit, onTerms: () -> Unit, onUsage: () -> Unit, openIntent: (Intent) -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val key by vm.key.collectAsStateWithLifecycle()
    val preferences by vm.preferenceWrites.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    val accountActionBusy = signingOut || deletionRequest.busy
    val columns = if (LocalConfiguration.current.screenWidthDp >= 600) 2 else 1
    SettingsPage("Settings", onBack, band = "Manage your app and connections") {
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = colors.surface,
                border = BorderStroke(1.dp, colors.border),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.primaryTint,
                        contentColor = colors.accent,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(painterResource(AppIcons.person), null, Modifier.size(22.dp))
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(account.displayName, style = MaterialTheme.typography.labelLarge)
                        Text(account.email, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                    TextButton(
                        enabled = !accountActionBusy && !deletionRequest.dialogOpen,
                        onClick = { confirmSignOut = true },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = colors.danger,
                            disabledContentColor = colors.muted,
                        ),
                    ) {
                        Text(if (signingOut) "Signing out..." else "Sign out")
                    }
                }
            }
        }
        item {
            FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = columns,
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val width = Modifier.fillMaxWidth(if (columns == 2) .48f else 1f)
                SettingsTile("AI setup", if (key.ending == null) "Not set up" else "Key saved", AppIcons.key, width, onAiSetup)
                SettingsTile("Health Connect", "What Ahaarly reads and writes", AppIcons.link, width, onHealthConnect)
                SettingsTile("Backup", "Google Drive and backup files", AppIcons.backup, width, onBackup)
                SettingsTile("Usage", "Claude requests and token use", AppIcons.dashboard, width, onUsage)
                SettingsTile("Privacy Policy", "How Ahaarly handles your data", AppIcons.privacy, width, onPrivacy)
                SettingsTile("Terms of Service", "Eligibility and conditions of use", AppIcons.info, width, onTerms)
            }
        }
        settings?.let { value ->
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
                SettingsControlCard("Quick logging") {
                    GlassSizeField(value.dashboard.quickGlassMl, vm::setGlassSize,
                        enabled = preferences.canEdit(SettingsPreference.GLASS_SIZE))
                    PreferenceFeedbackRow(preferences, SettingsPreference.GLASS_SIZE, vm::retryPreference)
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Save packaged foods to My Foods", style = MaterialTheme.typography.labelLarge)
                            Text("Save complete packaged products when you confirm a food log. When off, you can save them from the receipt.",
                                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                        }
                        Switch(checked = value.savePackagedFoods, onCheckedChange = vm::setSavePackagedFoods,
                            enabled = preferences.canEdit(SettingsPreference.PACKAGED_FOODS))
                    }
                    PreferenceFeedbackRow(preferences, SettingsPreference.PACKAGED_FOODS, vm::retryPreference)
                    if (com.piyushdoorwar.ahaarly.BuildConfig.LABEL_INSIGHTS_AVAILABLE) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Show label insights", style = MaterialTheme.typography.labelLarge)
                            Text("Show experimental nutrient labels for packaged foods. Changes only what you see.",
                                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                        }
                        Switch(checked = value.showLabelInsights, onCheckedChange = vm::setShowLabelInsights,
                            enabled = preferences.canEdit(SettingsPreference.LABEL_INSIGHTS))
                    }
                    PreferenceFeedbackRow(preferences, SettingsPreference.LABEL_INSIGHTS, vm::retryPreference)
                    }
                }
            }
            item {
                SettingsControlCard("Meal planning") {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Meal plan suggestion", style = MaterialTheme.typography.labelLarge)
                            Text("Suggest a meal plan in today's chat. Manual planning is always available.",
                                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                        }
                        Switch(checked = value.mealPlanSuggestion, onCheckedChange = vm::setMealPlanSuggestion,
                            enabled = preferences.canEdit(SettingsPreference.MEAL_SUGGESTION))
                    }
                    PreferenceFeedbackRow(preferences, SettingsPreference.MEAL_SUGGESTION, vm::retryPreference)
                }
            }
            item {
                SettingsSection("Privacy") {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Share new products with Ahaarly", style = MaterialTheme.typography.labelLarge)
                            Text("When you photograph or scan a packaged food Ahaarly does not know yet, its barcode, name, brand, pack size and label nutrition are sent for review. Never your photos or what you ate.",
                                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                        }
                        Switch(checked = value.shareCatalogProducts, onCheckedChange = vm::setShareCatalogProducts,
                            enabled = preferences.canEdit(SettingsPreference.CATALOG_SHARING))
                    }
                    PreferenceFeedbackRow(preferences, SettingsPreference.CATALOG_SHARING, vm::retryPreference)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Diagnostics and usage", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Send anonymous feature usage counts and crash reports to Ahaarly. Never includes food logs, chats, photos, or API keys.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.muted,
                            )
                        }
                        Switch(
                            checked = value.diagnosticsEnabled,
                            onCheckedChange = vm::setDiagnosticsEnabled,
                            enabled = preferences.canEdit(SettingsPreference.DIAGNOSTICS),
                        )
                    }
                    PreferenceFeedbackRow(preferences, SettingsPreference.DIAGNOSTICS, vm::retryPreference)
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
        item {
            SettingsControlCard("Account management") {
                Text("Request removal of your Ahaarly account. Data on this phone and in Google Drive remains under your control.",
                    color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onOpenDeletion, enabled = !accountActionBusy,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.danger, disabledContentColor = colors.muted)) {
                    Text(if (deletionRequest.busy) "Submitting request…" else "Request account deletion")
                }
            }
        }
    }
    if (deletionRequest.dialogOpen) AlertDialog(
        onDismissRequest = onDismissDeletion,
        title = { Text("Request account deletion?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            TextButton(onClick = onDismissDeletion, enabled = !deletionRequest.busy) { Text("Cancel") }
        },
    )
    if (confirmSignOut && !deletionRequest.dialogOpen) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out of Ahaarly?") },
            text = {
                Text("Your food log, chats, and saved foods stay on this phone. Sign in with Google again anytime to continue using Ahaarly.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    onSignOut()
                }) { Text("Sign out", color = colors.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") }
            },
        )
    }
}


@Composable
internal fun PreferenceFeedbackRow(state: PreferenceWriteFeedback, key: PreferenceKey, retry: (PreferenceKey) -> Unit) {
    val colors = LocalAhaarlyColors.current
    if (state.active == key) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActivityProgress(Modifier.size(18.dp))
            Text("Saving…", color = colors.muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    } else state.failures[key]?.let { failure ->
        Text(failure.message, color = colors.warning, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        TextButton(onClick = { retry(key) }, enabled = state.active == null) { Text("Retry") }
    }
}

@Composable
fun AiSetupScreen(vm: SettingsViewModel, firstRun: Boolean = false,
    onVerifiedSaved: (() -> Unit)? = null, onBack: () -> Unit) {
    val key by vm.key.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val input = remember { TextFieldState() }
    val suffix = key.ending
    var replacing by remember { mutableStateOf(false) }
    val removal by vm.keyRemoval.collectAsStateWithLifecycle()
    LaunchedEffect(removal.completed) {
        if (removal.completed) {
            replacing = false
            input.edit { replace(0, length, "") }
        }
    }
    var awaitingSaveId by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var linkError by remember { mutableStateOf(false) }
    LaunchedEffect(key.verifiedSaveId, awaitingSaveId) {
        if (AiSetupPolicy.resumeAfterSave(awaitingSaveId, key.verifiedSaveId)) {
            awaitingSaveId = null
            onVerifiedSaved?.invoke()
        }
    }
    BackHandler(enabled = firstRun) { if (!key.busy) onBack() }

    SettingsPage(if (firstRun) "Set up AI" else "AI setup", { if (!key.busy) onBack() }) {
        item {
            SettingsSection("AI is optional", separated = false) {
                Text("Ahaarly's nutrition figures are estimates, not medical advice.")
                Text("Use your own Anthropic API key for descriptions, photos and questions. Anthropic bills you directly. You can still log simple entries, saved foods and water without AI.")
                AiSetupCostNote()
                TextButton(enabled = !key.busy, onClick = {
                    linkError = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, AiSetupPolicy.API_KEYS_URL.toUri())) }.isFailure
                }) { Text("Get a key") }
                if (linkError) Text("Open the Claude Console in your browser to create a key.", color = colors.warning)
            }
        }
        item {
            SettingsSection("Anthropic API key", separated = false) {
                val cannotRead = key.message == "Couldn't access the encrypted API key."
                if (suffix == null || replacing) {
                    // ST-05a: the password field appears only when adding or replacing a key.
                    if (suffix == null) Text("Not set up", color = colors.muted,
                        style = MaterialTheme.typography.bodyMedium)
                    OutlinedSecureTextField(
                        state = input,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (suffix == null) "API key" else "New API key") },
                        enabled = !key.busy,
                        shape = MaterialTheme.shapes.medium,
                    )
                    if (!key.busy && input.text.isBlank()) Text("Enter your Anthropic API key to save.",
                        color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                    PrimaryButton(enabled = !key.busy && input.text.isNotBlank(), modifier = Modifier.fillMaxWidth(), onClick = {
                        val entered = input.text.toString()
                        if (entered.isNotBlank()) {
                            input.edit { replace(0, length, "") }
                            replacing = false
                            awaitingSaveId = vm.saveKey(entered)
                        }
                    }) { Text(if (key.busy) "Working…" else "Save key") }
                    if (replacing) TextButton(enabled = !key.busy, modifier = Modifier.fillMaxWidth(), onClick = {
                        input.edit { replace(0, length, "") }
                        replacing = false
                    }) { Text("Cancel") }
                    key.message?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    if (suffix == null && cannotRead) {
                        TooltipIconButton(AppIcons.delete, "Remove key", tint = colors.danger, enabled = !key.busy) {
                            vm.requestKeyRemoval()
                        }
                    }
                    if (removal.keyDeleted && !removal.completed && !removal.dialogOpen) {
                        TextButton(onClick = vm::requestKeyRemoval, enabled = !key.busy) {
                            Text("Retry model cleanup")
                        }
                    }
                } else {
                    Surface(shape = MaterialTheme.shapes.large, color = colors.surface, border = BorderStroke(1.dp, colors.border)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = CircleShape, color = colors.primaryTint, contentColor = colors.accent,
                                    modifier = Modifier.size(40.dp)) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(painterResource(AppIcons.key), null, Modifier.size(22.dp))
                                    }
                                }
                                Column(Modifier.weight(1f)) {
                                    Text("Key saved", style = MaterialTheme.typography.labelLarge)
                                    Text("Ends in ...$suffix", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TooltipIconButton(AppIcons.edit, "Replace key", tint = colors.ink, enabled = !key.busy) {
                                        replacing = true
                                    }
                                    TooltipIconButton(AppIcons.delete, "Remove key", tint = colors.danger, enabled = !key.busy) {
                                        vm.requestKeyRemoval()
                                    }
                                }
                            }
                            OutlinedButton(onClick = vm::testKey, enabled = !key.busy,
                                modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
                                Text(if (key.busy) "Checking key…" else "Test key")
                            }
                            (key.message ?: if (key.busy) "Checking Claude connection…" else null)?.let {
                                Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            }
                        }
                    }
                }
            }
        }
        if (firstRun) item {
            TextButton(enabled = !key.busy, modifier = Modifier.fillMaxWidth(), onClick = onBack) {
                Text(if (suffix == null) "Skip for now" else "Continue")
            }
        }
        val value = settings
        if (suffix != null && value != null) {
            item {
                SettingsSection("Models", action = {
                    if (key.busy) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            ActivityProgress(Modifier.size(22.dp))
                        }
                    } else HeaderIcon(AppIcons.refresh, "Refresh models", Modifier, tint = colors.muted, onClick = vm::testKey)
                }) {
                    // ST-06, MR-02: shown for transparency; the app routes each message itself.
                    fun name(tier: ModelTier) = ModelRouting.model(value.models, tier).let { id ->
                        value.models.find { it.id == id }?.name ?: id
                    }
                    Text("Ahaarly picks the model for each message.", style = MaterialTheme.typography.bodyMedium)
                    Text("Typed messages: ${name(ModelTier.FAST)}", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                    Text("Messages with photos: ${name(ModelTier.DEEP)}", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    if (removal.dialogOpen) AlertDialog(
        onDismissRequest = vm::cancelKeyRemoval,
        title = { Text(if (removal.keyDeleted) "Finish key removal" else "Remove API key?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (removal.keyDeleted) "Your API key has been removed. Finish clearing the cached models."
                    else "Ahaarly can't talk to Claude until you add a key again.")
                if (removal.busy) Text("Removing…",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                removal.error?.let {
                    Text(it, color = colors.warning,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = vm::removeKey, enabled = !key.busy && !removal.busy) {
                Text(when {
                    removal.busy -> "Removing…"
                    removal.error != null -> "Retry"
                    else -> "Remove"
                }, color = colors.danger)
            }
        },
        dismissButton = {
            TextButton(onClick = vm::cancelKeyRemoval, enabled = !removal.busy) { Text("Cancel") }
        },
    )
}

@Composable
internal fun SettingsPage(title: String, onBack: () -> Unit, band: String? = null, items: LazyListScope.() -> Unit) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val list = rememberLazyListState()
        if (band == null) {
            Row(
                Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderIcon(AppIcons.back, "Back", onBack)
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            HorizontalDivider(color = colors.border)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth(), state = list,
                contentPadding = if (band == null) PaddingValues(AhaarlySpacing.l) else PaddingValues(start = AhaarlySpacing.l, end = AhaarlySpacing.l, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (band != null) pageBand(title, band, onBack)
                items()
            }
            if (band != null) PinnedPageBar(title, list, onBack, modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}

@Composable
private fun SettingsTile(title: String, description: String, icon: Int, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    InteractiveCard(onClick, modifier) {
        IconTile(icon)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
        Icon(painterResource(AppIcons.next), null, Modifier.size(20.dp), tint = colors.muted)
    }
}

@Composable
private fun SettingsControlCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalAhaarlyColors.current
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surface,
        border = BorderStroke(1.dp, colors.border)) {
        Column(Modifier.padding(16.dp)) { SettingsSection(title, separated = false, content = content) }
    }
}

@Composable
internal fun SettingsSection(
    title: String,
    separated: Boolean = true,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (separated) HorizontalDivider(Modifier.padding(bottom = 8.dp), color = colors.border)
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
) {
    val colors = LocalAhaarlyColors.current
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = if (enabled) colors.ink else colors.muted)
            detail?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium) }
        }
        Icon(painterResource(AppIcons.next), null, Modifier.size(20.dp), tint = colors.muted)
    }
}
