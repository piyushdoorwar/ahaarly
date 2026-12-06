package com.piyushdoorwar.ahaarly.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.UsageRow
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SettingsScreen(
    vm: SettingsViewModel, updates: UpdateViewModel, onBack: () -> Unit,
    onPrivacy: () -> Unit, onUsage: () -> Unit, openIntent: (Intent) -> Unit,
) {
    val key by vm.key.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val permissions by vm.permissions.collectAsStateWithLifecycle()
    val about by updates.about.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val launcher = rememberLauncherForActivityResult(vm.gateway.permissionContract()) { vm.refreshPermissions() }
    val input = remember { TextFieldState() }
    LaunchedEffect(key.message) {
        if (key.message == "Key saved" || key.message == "Key removed") input.edit { replace(0, length, "") }
    }
    LazyColumn(
        Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { SettingsHeading("Settings", onBack) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Anthropic API key", style = MaterialTheme.typography.titleMedium)
                key.ending?.let { Text("Key saved (ends in ...$it)", color = colors.muted) }
                OutlinedSecureTextField(
                    state = input, modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (key.ending == null) "API key" else "Replace API key") },
                    enabled = !key.busy,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !key.busy && input.text.isNotBlank(), onClick = { vm.saveKey(input.text.toString()) }) { Text("Save key") }
                    OutlinedButton(enabled = !key.busy && key.ending != null, onClick = vm::testKey) { Text("Test key") }
                }
                if (key.ending != null || key.message == "Couldn't access the encrypted API key.") TextButton(enabled = !key.busy, onClick = vm::removeKey) { Text("Remove key") }
                key.message?.let { Text(it, color = colors.muted) }
            }
        }
        settings?.let { value ->
            item {
                HorizontalDivider(color = colors.border)
                val options = listOf(null to "Automatic") + value.models.map { it.id to it.name }
                val chatName = value.models.find { it.id == value.chatModel }?.name ?: value.chatModel
                val summaryName = value.models.find { it.id == value.summaryModel }?.name ?: value.summaryModel
                Choice("Chat model", chatName, options, enabled = !key.busy) { vm.selectModel(it, false) }
                if (value.missing(value.chatSelection)) Text("The saved chat model is unavailable. Using $chatName.", color = colors.warning)
                Choice("Summary model", summaryName, options, enabled = !key.busy) { vm.selectModel(it, true) }
                if (value.missing(value.summarySelection)) Text("The saved summary model is unavailable. Using $summaryName.", color = colors.warning)
                if (key.ending != null) TextButton(enabled = !key.busy, onClick = vm::testKey) { Text("Refresh models") }
                val efforts = listOf("low" to "Low", "medium" to "Medium", "high" to "High")
                Choice("Chat effort", efforts.first { it.first == value.effort }.second, efforts) {
                    it?.let(vm::setEffort)
                }
                val photoDays = listOf("7" to "7 days", "30" to "30 days", "90" to "90 days", "0" to "Keep forever")
                Choice("Keep photos", photoDays.first { it.first == value.photoDays.toString() }.second, photoDays) {
                    it?.toInt()?.let(vm::setPhotoDays)
                }
            }
        }
        item {
            HorizontalDivider(color = colors.border)
            Text("Health Connect", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
            if (vm.gateway.availability() == HealthConnectGateway.Availability.AVAILABLE) {
                val mayWrite = vm.gateway.writePermission in permissions
                val mayRead = vm.gateway.readPermission in permissions
                Text(
                    when {
                        mayWrite && mayRead -> "Nutrition read and write access is enabled."
                        mayWrite -> "Ahaarly can save nutrition. Read access lets it verify saved records."
                        else -> "Allow nutrition access to save approved items and check what Health Connect stored."
                    },
                    color = colors.muted,
                )
                if (!mayRead || !mayWrite) OutlinedButton(
                    onClick = { launcher.launch(vm.gateway.permissions) },
                ) { Text("Allow Health Connect") }
            } else Text("Health Connect is unavailable on this device.", color = colors.muted)
            TextButton(onClick = onUsage) { Text("Usage") }
            TextButton(onClick = onPrivacy) { Text("Privacy") }
        }
        item {
            HorizontalDivider(color = colors.border)
            Text("About", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
            Text("Ahaarly ${about.version}", color = colors.muted)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Check for updates automatically", Modifier.weight(1f))
                Switch(checked = about.automatic, onCheckedChange = updates::setAutomatic)
            }
            Text(about.status, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            TextButton(enabled = !about.checking, onClick = updates::checkManually) { Text("Check for updates") }
            TextButton(onClick = {
                openIntent(Intent(Intent.ACTION_VIEW, "https://github.com/piyushdoorwar/ahaarly".toUri()))
            }) { Text("Source code and licence") }
        }
    }
}

@Composable
private fun Choice(
    title: String, selected: String, items: List<Pair<String?, String>>, enabled: Boolean = true,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        OutlinedButton(enabled = enabled, onClick = { expanded = true }) { Text(selected) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            items.forEach { (id, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; onSelect(id) })
            }
        }
    }
}

@Composable
fun UsageScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val calls by vm.usage.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val today = DayBoundary.dayOf(Instant.now(), zone)
    val dateFormat = remember { DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH) }
    LazyColumn(
        Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { SettingsHeading("Usage", onBack) }
        item {
            for ((label, days) in listOf("Today" to 1L, "Last 7 days" to 7L, "Last 30 days" to 30L)) {
                val start = DayBoundary.startOf(today.minusDays(days - 1), zone).toInstant().toEpochMilli()
                val included = calls.filter { it.created_at >= start }
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(usageText(included))
            }
        }
        if (calls.isEmpty()) item { Text("No Claude calls yet.") }
        items(calls, key = { it.id }) { call ->
            HorizontalDivider()
            Text("${Instant.ofEpochMilli(call.created_at).atZone(zone).format(dateFormat)} · ${call.purpose.replace('_', ' ')}")
            Text(call.model, style = MaterialTheme.typography.labelLarge)
            Text(usageText(listOf(call)), style = MaterialTheme.typography.bodyMedium)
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

@Composable
private fun SettingsHeading(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("Back") }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
    }
}

private fun usageText(calls: List<UsageRow>): String =
    "Input ${calls.sumOf { it.input_tokens }} · Output ${calls.sumOf { it.output_tokens }}" +
        " · Cache write ${calls.sumOf { it.cache_creation_tokens }} · Cache read ${calls.sumOf { it.cache_read_tokens }}"
