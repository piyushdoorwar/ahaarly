package com.piyushdoorwar.ahaarly.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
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
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.UsageRow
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
fun SettingsScreen(
    vm: SettingsViewModel, updates: UpdateViewModel, onBack: () -> Unit,
    onAiSetup: () -> Unit, onPrivacy: () -> Unit, onUsage: () -> Unit, openIntent: (Intent) -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val permissions by vm.permissions.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val launcher = rememberLauncherForActivityResult(vm.gateway.permissionContract()) { vm.refreshPermissions() }

    SettingsPage("Settings", onBack) {
        item { SettingsRow("AI setup", onClick = onAiSetup, detail = "API key, models, and effort") }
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
private fun AppUpdates(updates: UpdateViewModel, openIntent: (Intent) -> Unit) {
    val about by updates.about.collectAsStateWithLifecycle()
    val update by updates.state.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("App updates", style = MaterialTheme.typography.titleMedium)
        Text("Installed version ${about.version}", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        when (val state = update) {
            UpdateUiState.Hidden -> {
                Text(if (about.checking) "Checking for updates…" else about.status)
                PrimaryButton(updates::checkManually, enabled = !about.checking) { Text("Check for updates") }
            }
            is UpdateUiState.Available -> {
                Text("Ahaarly ${state.release.version} is available", style = MaterialTheme.typography.titleMedium)
                PrimaryButton(updates::update) { Text("Download and install") }
            }
            is UpdateUiState.NeedsPermission -> {
                Text("Allow Ahaarly to install its update, then return here.")
                PrimaryButton({ openIntent(updates.permissionSettingsIntent()) }) { Text("Allow installs") }
            }
            is UpdateUiState.Downloading -> {
                Text("Downloading Ahaarly ${state.release.version}…")
                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            }
            is UpdateUiState.Installing -> Text("Confirm the update in the Android prompt.")
            is UpdateUiState.Failed -> {
                Text(state.message, color = colors.warning)
                if (state.canRetry) {
                    PrimaryButton(updates::update) { Text("Try again") }
                } else {
                    PrimaryButton(updates::checkManually, enabled = !about.checking) {
                        Text(if (about.checking) "Checking for updates…" else "Check for updates")
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Check for updates automatically", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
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

    SettingsPage("AI setup", onBack) {
        item {
            SettingsSection("Anthropic API key", separated = false) {
                if (suffix == null) {
                    Text("Connect Claude to send meal descriptions and photos.", color = colors.muted,
                        style = MaterialTheme.typography.bodyMedium)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_check), null, Modifier.size(16.dp), tint = colors.accent)
                        Text("Key saved (ends in ...$suffix)", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedSecureTextField(
                    state = input,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (suffix == null) "API key" else "Replace API key") },
                    enabled = !key.busy,
                    shape = MaterialTheme.shapes.medium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PrimaryButton(enabled = !key.busy && input.text.isNotBlank(), onClick = {
                        val entered = input.text.toString()
                        if (entered.isNotBlank()) {
                            input.edit { replace(0, length, "") }
                            vm.saveKey(entered)
                        }
                    }) { Text("Save key") }
                    if (suffix != null) {
                        TextButton(enabled = !key.busy, onClick = vm::testKey, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Test key")
                        }
                    }
                    if (suffix != null || key.message == "Couldn't access the encrypted API key.") {
                        TextButton(
                            enabled = !key.busy,
                            onClick = {
                                input.edit { replace(0, length, "") }
                                vm.removeKey()
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.danger, disabledContentColor = colors.muted),
                        ) { Text("Remove key") }
                    }
                }
                key.message?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium) }
            }
        }
        val value = settings
        if (suffix != null && value != null) {
            item {
                SettingsSection("Chat preferences") {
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
                    TextButton(enabled = !key.busy, onClick = vm::testKey) { Text("Refresh models") }
                    val efforts = listOf("low" to "Low", "medium" to "Medium", "high" to "High")
                    Choice("Chat effort", efforts.first { it.first == value.effort }.second, efforts) { it?.let(vm::setEffort) }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(title: String, onBack: () -> Unit, items: LazyListScope.() -> Unit) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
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
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (separated) HorizontalDivider(Modifier.padding(bottom = 8.dp), color = colors.border)
        Text(title, style = MaterialTheme.typography.titleMedium)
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

@Composable
fun UsageScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val calls by vm.usage.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    var confirm by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val today = DayBoundary.dayOf(Instant.now(), zone)
    val dateFormat = remember { DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH) }
    SettingsPage("Usage", onBack) {
        item {
            SettingsSection("Token totals", separated = false) {
                for ((label, days) in listOf("Today" to 1L, "Last 7 days" to 7L, "Last 30 days" to 30L)) {
                    val start = DayBoundary.startOf(today.minusDays(days - 1), zone).toInstant().toEpochMilli()
                    Column {
                        Text(label, style = MaterialTheme.typography.titleSmall)
                        Text(usageText(calls.filter { it.created_at >= start }), color = colors.muted,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (calls.isEmpty()) item {
            Text("No Claude calls yet.", color = colors.muted, modifier = Modifier.padding(horizontal = 4.dp))
        }
        items(calls, key = { it.id }) { call ->
            val whenCalled = Instant.ofEpochMilli(call.created_at).atZone(zone).format(dateFormat)
            SettingsSection("$whenCalled · ${call.purpose.replace('_', ' ')}") {
                Text(call.model, style = MaterialTheme.typography.labelLarge)
                Text(usageText(listOf(call)), color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (calls.isNotEmpty()) item { TextButton(onClick = { confirm = true }) { Text("Clear usage log") } }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("Clear usage log?") },
        text = { Text("This removes all saved API usage rows.") },
        confirmButton = { TextButton(onClick = { vm.clearUsage(); confirm = false }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
    )
}

private fun usageText(calls: List<UsageRow>): String =
    "Input ${calls.sumOf { it.input_tokens }} · Output ${calls.sumOf { it.output_tokens }}" +
        " · Cache write ${calls.sumOf { it.cache_creation_tokens }} · Cache read ${calls.sumOf { it.cache_read_tokens }}"
