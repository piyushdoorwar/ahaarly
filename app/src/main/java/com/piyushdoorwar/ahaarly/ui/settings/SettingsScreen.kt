package com.piyushdoorwar.ahaarly.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.material3.Surface
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.UsageRow
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.ui.dashboard.DashboardViewModel
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateUiState
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun SettingsScreen(
    vm: SettingsViewModel, updates: UpdateViewModel, dashboard: DashboardViewModel, onBack: () -> Unit,
    onAiSetup: () -> Unit, onBackup: () -> Unit, onPrivacy: () -> Unit, onUsage: () -> Unit, openIntent: (Intent) -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val permissions by vm.permissions.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val launcher = rememberLauncherForActivityResult(vm.gateway.permissionContract()) { vm.refreshPermissions() }
    var pendingKind by rememberSaveable { mutableStateOf<HealthKind?>(null) }
    var manageError by rememberSaveable { mutableStateOf(false) }
    val kindLauncher = rememberLauncherForActivityResult(vm.gateway.permissionContract()) { granted ->
        pendingKind?.let { kind -> if (vm.gateway.permission(kind) in granted) vm.setShared(kind, true) }
        pendingKind = null
        vm.refreshPermissions()
    }
    val historyLauncher = rememberLauncherForActivityResult(vm.gateway.permissionContract()) { granted ->
        vm.setOlderHistory(vm.gateway.historyPermission in granted)
        vm.refreshPermissions()
    }

    var pendingSource by rememberSaveable { mutableStateOf<DashboardSource?>(null) }
    val dashboardLauncher = rememberLauncherForActivityResult(vm.gateway.permissionContract()) { granted ->
        pendingSource?.let { dashboard.setSource(it, vm.gateway.dashboardPermission(it) in granted) }
        pendingSource = null
        vm.refreshPermissions()
    }
    val hydrationLauncher = rememberLauncherForActivityResult(vm.gateway.permissionContract()) { granted ->
        dashboard.setSync(vm.gateway.hydrationWritePermission in granted)
        vm.refreshPermissions()
    }
    SettingsPage("Settings", onBack) {
        item { SettingsRow("AI setup", onClick = onAiSetup, detail = "API key, models, and effort") }
        item { SettingsRow("Backup", onClick = onBackup, detail = "Export or restore a local backup file") }
        settings?.let { value ->
            item {
                SettingsSection("Photos") {
                    val options = listOf("7" to "7 days", "30" to "30 days", "90" to "90 days", "0" to "Keep forever")
                    Choice("Keep photos", options.first { it.first == value.photoDays.toString() }.second, options) {
                        it?.toInt()?.let(vm::setPhotoDays)
                    }
                }
            }
        }
        item {
            SettingsSection("Health Connect") {
                if (vm.gateway.availability() == HealthConnectGateway.Availability.AVAILABLE) {
                    val mayWrite = vm.gateway.writePermission in permissions
                    val mayRead = vm.gateway.readPermission in permissions
                    Text(
                        when {
                            mayWrite && mayRead -> "Nutrition read and write access is enabled."
                            mayWrite -> "Ahaarly can save nutrition. Read access lets it verify saved records."
                            else -> "Allow nutrition access to save approved items and check what Health Connect stored."
                        },
                        color = colors.muted, style = MaterialTheme.typography.bodyMedium,
                    )
                    if (!mayRead || !mayWrite) OutlinedButton(
                        onClick = { launcher.launch(vm.gateway.permissions) }, shape = MaterialTheme.shapes.medium,
                    ) { Text("Allow Health Connect") }
                    SettingsRow("Manage in Health Connect", onClick = {
                        manageError = try {
                            openIntent(vm.gateway.manageDataIntent())
                            false
                        } catch (_: ActivityNotFoundException) {
                            true
                        }
                    })
                    if (manageError) Text("Couldn't open Health Connect.", color = colors.warning)
                    Text("Dashboard", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
                    DashboardSource.entries.forEach { source ->
                        val permission = vm.gateway.dashboardPermission(source)
                        val on = source in settings?.dashboardSources.orEmpty()
                        HealthSwitch(source.label, on, enabled = settings != null) { wanted ->
                            if (!wanted || permission in permissions) dashboard.setSource(source, wanted)
                            else { pendingSource = source; dashboardLauncher.launch(setOf(permission)) }
                        }
                        if (on && permission !in permissions) Text("Reconnect from Dashboard to restore access.", color = colors.muted)
                    }
                    HealthSwitch("Sync drinks to Health Connect", settings?.hydrationSync == true, enabled = settings != null) { wanted ->
                        if (!wanted || vm.gateway.hydrationWritePermission in permissions) dashboard.setSync(wanted)
                        else hydrationLauncher.launch(setOf(vm.gateway.hydrationWritePermission))
                    }
                    if (settings?.hydrationSync == true && vm.gateway.hydrationWritePermission !in permissions) {
                        TextButton(onClick = { hydrationLauncher.launch(setOf(vm.gateway.hydrationWritePermission)) }) {
                            Text("Restore hydration write access")
                        }
                    }
                    // HX-01: each kind is off until I turn it on; Claude reads it only when it asks.
                    Text("Body and activity", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
                    Text("Let Claude read these when a question needs them, such as planning meals around your activity.",
                        color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                    HealthKind.entries.forEach { kind ->
                        val permission = vm.gateway.permission(kind)
                        val on = settings?.sharedKinds?.contains(kind) == true && permission in permissions
                        HealthSwitch(kind.label, on, enabled = settings != null) { wanted ->
                            when {
                                !wanted -> vm.setShared(kind, false)
                                permission in permissions -> vm.setShared(kind, true)
                                else -> { pendingKind = kind; kindLauncher.launch(setOf(permission)) }
                            }
                        }
                    }
                    if (settings?.sharedKinds.orEmpty().isNotEmpty()) Text(
                        "Turning a kind off stops Claude reading it. To remove the permission itself, use Health Connect.",
                        color = colors.muted, style = MaterialTheme.typography.bodySmall,
                    )
                    if (vm.gateway.supportsOlderHistory()) {
                        val granted = vm.gateway.historyPermission in permissions
                        val on = settings?.olderHistory == true && granted
                        val hasReadPermission = mayRead || HealthKind.entries.any { vm.gateway.permission(it) in permissions }
                        HealthSwitch("Older history", on, enabled = settings != null && (on || hasReadPermission)) { wanted ->
                            if (wanted && !granted) historyLauncher.launch(setOf(vm.gateway.historyPermission))
                            else vm.setOlderHistory(wanted)
                        }
                        Text(
                            if (hasReadPermission || on) "Read earlier nutrition records and shared body and activity data."
                            else "Allow nutrition or a body and activity read first.",
                            color = colors.muted, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                } else {
                    Text("Health Connect is unavailable on this device.", color = colors.muted)
                }
                SettingsRow("Usage", onClick = onUsage)
                SettingsRow("Privacy", onClick = onPrivacy)
            }
        }
        item {
            SettingsSection("About") {
                AppUpdates(updates, openIntent)
                SettingsRow("Source code and licence", onClick = {
                    openIntent(Intent(Intent.ACTION_VIEW, "https://github.com/piyushdoorwar/ahaarly".toUri()))
                })
            }
        }
    }
}

@Composable
private fun HealthSwitch(label: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Switch(checked = on, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun AppUpdates(updates: UpdateViewModel, openIntent: (Intent) -> Unit) {
    val about by updates.about.collectAsStateWithLifecycle()
    val update by updates.state.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val state = update
    // UP-03a: one Version row with the status beneath and a refresh icon for the manual check.
    val status = when (state) {
        UpdateUiState.Hidden -> if (about.checking) "Checking for updates…" else about.status
        is UpdateUiState.Available -> "Ahaarly ${state.release.version} is available"
        is UpdateUiState.NeedsPermission -> "Allow Ahaarly to install its update, then return here."
        is UpdateUiState.Downloading -> "Downloading Ahaarly ${state.release.version}…"
        is UpdateUiState.Installing -> "Confirm the update in the Android prompt."
        is UpdateUiState.Failed -> state.message
    }
    val canCheck = state is UpdateUiState.Hidden || state is UpdateUiState.Available ||
        (state is UpdateUiState.Failed && !state.canRetry)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Version ${about.version}", style = MaterialTheme.typography.labelLarge)
                Text(status, style = MaterialTheme.typography.bodyMedium,
                    color = if (state is UpdateUiState.Failed) colors.warning else colors.muted)
            }
            if (about.checking) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            } else {
                HeaderIcon(R.drawable.ic_refresh, "Check for updates", Modifier, tint = colors.muted,
                    enabled = canCheck, onClick = updates::checkManually)
            }
        }
        when (state) {
            is UpdateUiState.Available -> PrimaryButton(updates::update, Modifier.fillMaxWidth()) { Text("Download and install") }
            is UpdateUiState.NeedsPermission -> PrimaryButton({ openIntent(updates.permissionSettingsIntent()) },
                Modifier.fillMaxWidth()) { Text("Allow installs") }
            is UpdateUiState.Downloading -> LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            is UpdateUiState.Failed -> if (state.canRetry) {
                PrimaryButton(updates::update, Modifier.fillMaxWidth()) { Text("Try again") }
            }
            else -> Unit
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Check for updates automatically", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Switch(checked = about.automatic, onCheckedChange = updates::setAutomatic)
        }
    }
}

@Composable
fun AiSetupScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val key by vm.key.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val input = remember { TextFieldState() }
    val suffix = key.ending
    var replacing by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    SettingsPage("AI setup", onBack) {
        item {
            SettingsSection("Anthropic API key", separated = false) {
                val cannotRead = key.message == "Couldn't access the encrypted API key."
                if (suffix == null || replacing) {
                    // ST-05a: the password field appears only when adding or replacing a key.
                    if (suffix == null) Text("Connect Claude to send meal descriptions and photos.", color = colors.muted,
                        style = MaterialTheme.typography.bodyMedium)
                    OutlinedSecureTextField(
                        state = input,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (suffix == null) "API key" else "New API key") },
                        enabled = !key.busy,
                        shape = MaterialTheme.shapes.medium,
                    )
                    PrimaryButton(enabled = !key.busy && input.text.isNotBlank(), modifier = Modifier.fillMaxWidth(), onClick = {
                        val entered = input.text.toString()
                        if (entered.isNotBlank()) {
                            input.edit { replace(0, length, "") }
                            replacing = false
                            vm.saveKey(entered)
                        }
                    }) { Text("Save key") }
                    if (replacing) TextButton(enabled = !key.busy, modifier = Modifier.fillMaxWidth(), onClick = {
                        input.edit { replace(0, length, "") }
                        replacing = false
                    }) { Text("Cancel") }
                    key.message?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium) }
                    if (suffix == null && cannotRead) TextButton(
                        enabled = !key.busy, onClick = { confirmRemove = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.danger, disabledContentColor = colors.muted),
                    ) { Text("Remove key") }
                } else {
                    Surface(shape = MaterialTheme.shapes.large, color = colors.surface, border = BorderStroke(1.dp, colors.border)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = CircleShape, color = colors.primaryTint, contentColor = colors.accent,
                                    modifier = Modifier.size(40.dp)) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(painterResource(R.drawable.ic_key), null, Modifier.size(22.dp))
                                    }
                                }
                                Column(Modifier.weight(1f)) {
                                    Text("Key saved", style = MaterialTheme.typography.labelLarge)
                                    Text("Ends in ...$suffix", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                                }
                                if (key.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                            key.message?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium) }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = vm::testKey, enabled = !key.busy, shape = MaterialTheme.shapes.medium) {
                                    Text("Test key")
                                }
                                TextButton(onClick = { replacing = true }, enabled = !key.busy) { Text("Replace") }
                                Spacer(Modifier.weight(1f))
                                TextButton(
                                    enabled = !key.busy, onClick = { confirmRemove = true },
                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.danger, disabledContentColor = colors.muted),
                                ) { Text("Remove") }
                            }
                        }
                    }
                }
            }
        }
        val value = settings
        if (suffix != null && value != null) {
            item {
                SettingsSection("Chat preferences", action = {
                    if (key.busy) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                    } else HeaderIcon(R.drawable.ic_refresh, "Refresh models", Modifier, tint = colors.muted, onClick = vm::testKey)
                }) {
                    val options = listOf(null to "Automatic") + value.models.map { it.id to it.name }
                    val chatName = value.models.find { it.id == value.chatModel }?.name ?: value.chatModel
                    val summaryName = value.models.find { it.id == value.summaryModel }?.name ?: value.summaryModel
                    Choice("Chat model", chatName, options, enabled = !key.busy) { vm.selectModel(it, false) }
                    if (value.missing(value.chatSelection)) {
                        Text("The saved chat model is unavailable. Using $chatName.", color = colors.warning)
                    }
                    Choice("Summary model", summaryName, options, enabled = !key.busy) { vm.selectModel(it, true) }
                    if (value.missing(value.summarySelection)) {
                        Text("The saved summary model is unavailable. Using $summaryName.", color = colors.warning)
                    }
                    val efforts = listOf("low" to "Low", "medium" to "Medium", "high" to "High")
                    Choice("Chat effort", efforts.first { it.first == value.effort }.second, efforts) { it?.let(vm::setEffort) }
                }
            }
        }
    }
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false }, title = { Text("Remove API key?") },
        text = { Text("Ahaarly can't talk to Claude until you add a key again.") },
        confirmButton = { TextButton(onClick = {
            confirmRemove = false
            replacing = false
            input.edit { replace(0, length, "") }
            vm.removeKey()
        }) { Text("Remove", color = colors.danger) } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
    )
}

@Composable
internal fun SettingsPage(title: String, onBack: () -> Unit, items: LazyListScope.() -> Unit) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderIcon(R.drawable.ic_back, "Back", onBack)
            Text(title, style = MaterialTheme.typography.titleLarge)
        }
        HorizontalDivider(color = colors.border)
        LazyColumn(
            Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = items,
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    separated: Boolean = true,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (separated) HorizontalDivider(Modifier.padding(bottom = 8.dp), color = colors.border)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            action?.invoke()
        }
        content()
    }
}

@Composable
private fun SettingsRow(
    title: String,
    onClick: () -> Unit,
    detail: String? = null,
    enabled: Boolean = true,
    menu: Boolean = false,
) {
    val colors = LocalAhaarlyColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = if (enabled) colors.ink else colors.muted)
            detail?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium) }
        }
        Icon(painterResource(R.drawable.ic_next), null,
            Modifier.size(20.dp).rotate(if (menu) 90f else 0f), tint = colors.muted)
    }
}

@Composable
private fun Choice(
    title: String, selected: String, items: List<Pair<String?, String>>, enabled: Boolean = true,
    onSelect: (String?) -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    var expanded by remember { mutableStateOf(false) }
    Column {
        SettingsRow(title, detail = selected, enabled = enabled, menu = true, onClick = { expanded = true })
        DropdownMenu(
            expanded = expanded, onDismissRequest = { expanded = false }, containerColor = colors.surface,
            shape = MaterialTheme.shapes.large, tonalElevation = 0.dp, shadowElevation = 0.dp, border = BorderStroke(1.dp, colors.border),
        ) {
            items.forEach { (id, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; onSelect(id) })
            }
        }
    }
}
