package com.piyushdoorwar.ahaarly.ui.settings

import android.Manifest
import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderSettings
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.data.reminders.WaterReminders
import com.piyushdoorwar.ahaarly.ui.components.AhaarlyFilterChip
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel
import com.piyushdoorwar.ahaarly.ui.components.SelectField
import com.piyushdoorwar.ahaarly.ui.components.SwitchRow
import com.piyushdoorwar.ahaarly.ui.components.safeStartActivity
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalTime

/** DH-29: whole-hour choices; the end is at least an hour after the start. */
internal fun waterReminderStartOptions(): List<String> = (0..22).map { WaterReminderSettings.format(LocalTime.of(it, 0)) }
internal fun waterReminderEndOptions(start: String): List<String> {
    val from = LocalTime.parse(start).hour
    return ((from + 1)..23).map { WaterReminderSettings.format(LocalTime.of(it, 0)) }
}

/** DH-29: a new start keeps a valid window by moving the end to an hour later when needed. */
internal fun withWaterReminderStart(current: WaterReminderSettings, start: String): WaterReminderSettings {
    val end = if (current.copy(start = start).valid()) current.end
        else WaterReminderSettings.format(LocalTime.parse(start).plusHours(1))
    return current.copy(start = start, end = end)
}

internal const val WATER_REMINDER_BLOCKED = "Notifications are blocked. Allow them in the phone's settings."
internal const val OPEN_SETTINGS_FAILED = "Couldn't open settings. Open the phone's Settings app instead."
internal const val WATER_REMINDER_BEST_EFFORT = "Reminders can arrive late when the phone is saving battery."

/**
 * DH-28..DH-32 / PR-17: after Glass size in Daily targets. Saves at once, outside the Save
 * changes draft (PR-18). The window and interval rows show only while the switch is On.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WaterReminderSection(vm: SettingsViewModel, settings: Settings) {
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    val writes by vm.preferenceWrites.collectAsStateWithLifecycle()
    val value = settings.waterReminder
    var granted by remember { mutableStateOf(WaterReminders.permissionGranted(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = WaterReminders.permissionGranted(context) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = WaterReminders.permissionGranted(context)
    }
    val editable = writes.canEdit(SettingsPreference.WATER_REMINDER)
    var openFailed by remember { mutableStateOf(false) }
    SwitchRow("Water reminders", value.on, onCheckedChange = { on ->
        vm.setWaterReminder(value.copy(on = on))
        // DH-28: turning the switch off and on is the one way the app asks again.
        if (on && !WaterReminders.permissionGranted(context)) {
            vm.markWaterReminderAsked()
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }, description = "A reminder to drink water when you have not logged a drink for a while.", enabled = editable)
    PreferenceFeedbackRow(writes, SettingsPreference.WATER_REMINDER, vm::retryPreference)
    if (!value.on) return
    if (settings.waterReminderAsked && !granted) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Text(WATER_REMINDER_BLOCKED, Modifier.weight(1f), color = colors.warning, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = {
                // LK-96: a phone without this screen shows a line instead of crashing.
                openFailed = !context.safeStartActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName))
            }) { Text("Open settings") }
        }
        if (openFailed) {
            Text(OPEN_SETTINGS_FAILED, color = colors.warning, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        SelectField("From", value.start, waterReminderStartOptions().map { it to it }, Modifier.weight(1f),
            enabled = editable) { start -> vm.setWaterReminder(withWaterReminderStart(value, start)) }
        SelectField("Until", value.end, waterReminderEndOptions(value.start).map { it to it }, Modifier.weight(1f),
            enabled = editable) { end -> vm.setWaterReminder(value.copy(end = end)) }
    }
    Text("Every", style = MaterialTheme.typography.titleSmall)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        WaterReminderSettings.INTERVALS.forEach { hours ->
            AhaarlyFilterChip(selected = value.intervalHours == hours, enabled = editable,
                onClick = { vm.setWaterReminder(value.copy(intervalHours = hours)) },
                label = { ChipLabel(if (hours == 1) "1 hour" else "$hours hours") })
        }
    }
    Text(WATER_REMINDER_BEST_EFFORT, style = MaterialTheme.typography.bodySmall, color = colors.muted)
}
