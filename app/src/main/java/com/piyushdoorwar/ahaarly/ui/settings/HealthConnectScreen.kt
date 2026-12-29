package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.piyushdoorwar.ahaarly.ui.components.safeOpenUrl
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
internal fun HealthConnectScreen(
    vm: SettingsViewModel, onBack: () -> Unit, openIntent: (Intent) -> Unit,
    /** CG-17: opens Profile > Daily targets. */
    openDailyTargets: () -> Unit = {},
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val preferences by vm.preferenceWrites.collectAsStateWithLifecycle()
    val permissions by vm.permissions.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val gateway = vm.gateway
    val available = gateway.availability() == HealthConnectGateway.Availability.AVAILABLE
    val mayRead = gateway.readPermission in permissions
    val mayWrite = gateway.writePermission in permissions
    var manageError by rememberSaveable { mutableStateOf(false) }
    var sharingExpanded by rememberSaveable { mutableStateOf(false) }

    val nutritionLauncher = rememberLauncherForActivityResult(gateway.permissionContract()) { vm.refreshPermissions() }
    var pendingSource by rememberSaveable { mutableStateOf<DashboardSource?>(null) }
    val dashboardLauncher = rememberLauncherForActivityResult(gateway.permissionContract()) { granted ->
        pendingSource?.let { source ->
            if (gateway.dashboardPermission(source) in granted) vm.setDashboardSource(source, true)
        }
        pendingSource = null
        vm.refreshPermissions()
    }
    fun requestSource(source: DashboardSource) {
        pendingSource = source
        dashboardLauncher.launch(setOf(gateway.dashboardPermission(source)))
    }

    val hydrationLauncher = rememberLauncherForActivityResult(gateway.permissionContract()) { granted ->
        if (gateway.hydrationWritePermission in granted) vm.setHydrationSync(true)
        vm.refreshPermissions()
    }
    var consentKind by rememberSaveable { mutableStateOf<HealthKind?>(null) }
    var pendingKind by rememberSaveable { mutableStateOf<HealthKind?>(null) }
    val kindLauncher = rememberLauncherForActivityResult(gateway.permissionContract()) { granted ->
        pendingKind?.let { kind -> if (gateway.permission(kind) in granted) vm.setShared(kind, true) }
        pendingKind = null
        vm.refreshPermissions()
    }
    consentKind?.let { kind ->
        AskDialog(
            onDismissRequest = { consentKind = null },
            title = { Text("Share ${kind.label.lowercase()} with Claude?") },
            text = { Text("Ahaarly will read this data from Health Connect and send daily summaries to Anthropic " +
                "(Claude) when a chat question needs them. The summaries are saved with that chat and can be " +
                "included in its backups. You can turn off sharing in Health Connect settings in Ahaarly.") },
            confirmButton = {
                TextButton(onClick = {
                    consentKind = null
                    val permission = gateway.permission(kind)
                    if (permission in permissions) vm.setShared(kind, true)
                    else {
                        pendingKind = kind
                        kindLauncher.launch(setOf(permission))
                    }
                }) { Text("Allow sharing") }
            },
            dismissButton = { TextButton(onClick = { consentKind = null }) { Text("Cancel") } },
        )
    }
    SettingsPage("Health Connect", onBack, groupSpacing = AhaarlySpacing.xl) {
        if (!available) {
            item { Text("Health Connect is unavailable on this device.", color = colors.muted) }
            // LK-96: the same way forward as onboarding (ON-09): the Play listing.
            item {
                val context = androidx.compose.ui.platform.LocalContext.current
                TextButton(onClick = {
                    context.safeOpenUrl(com.piyushdoorwar.ahaarly.ui.onboarding.HEALTH_CONNECT_LISTING)
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Get Health Connect", color = colors.accent) }
            }
            return@SettingsPage
        }

        item {
            SettingsStatusCard {
                SettingsHeadingText("Nutrition access",
                    when {
                        mayRead && mayWrite -> "Ahaarly can save and read nutrition records."
                        mayWrite -> "Ahaarly can save nutrition records. Read access is off."
                        mayRead -> "Ahaarly can read nutrition records. Write access is off."
                        else -> "Nutrition read and write access is off."
                    },
                )
                if (!mayRead || !mayWrite) {
                    OutlinedButton(
                        onClick = { nutritionLauncher.launch(gateway.permissions) }, shape = MaterialTheme.shapes.medium,
                    ) { Text("Allow nutrition access") }
                }
                SettingsRow("Manage in Health Connect", onClick = {
                    manageError = try {
                        openIntent(gateway.manageDataIntent())
                        false
                    } catch (_: ActivityNotFoundException) {
                        true
                    }
                })
                if (manageError) Text("Couldn't open Health Connect.", color = colors.warning)
            }
        }
        item {
            SettingsSection("Dashboard data", separated = false) {
                Text("Read data locally for your dashboard.", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                DashboardSource.entries.forEach { source ->
                    val (label, reconnectLabel) = when (source) {
                        DashboardSource.NUTRITION -> "Nutrition from other apps" to "Reconnect nutrition"
                        DashboardSource.HYDRATION -> "Drinks from other apps" to "Reconnect drinks"
                        DashboardSource.STEPS -> "Steps" to "Reconnect steps"
                    }
                    val granted = gateway.dashboardPermission(source) in permissions
                    val on = source in settings?.dashboardSources.orEmpty()
                    val key = HealthSwitchPreference.source(source)
                    HealthSwitch(label, on, enabled = settings != null && preferences.canEdit(key), paused = on && !granted) { wanted ->
                        if (!wanted || granted) vm.setDashboardSource(source, wanted)
                        else requestSource(source)
                    }
                    PreferenceFeedbackRow(preferences, key, vm::retryPreference)
                    if (on && !granted) {
                        TextButton(onClick = { requestSource(source) }) { Text(reconnectLabel) }
                    }
                }
                // CG-17, PT-22: local reads for the automatic targets, On while either is Automatic.
                SettingsRow("Automatic targets: weight, height, steps and active calories, read on this phone",
                    onClick = openDailyTargets,
                    detail = if (settings?.aboutMe?.automaticTargets == true) "On · Daily targets" else "Off · Daily targets")
            }
        }
        item {
            SettingsSection("Write to Health Connect", separated = false) {
                val hasWriteAccess = gateway.hydrationWritePermission in permissions
                val on = settings?.hydrationSync == true
                val key = HealthSwitchPreference.DRINK_SYNC
                HealthSwitch("Sync logged drinks", on, enabled = settings != null && preferences.canEdit(key),
                    paused = on && !hasWriteAccess) { wanted ->
                    if (!wanted || hasWriteAccess) vm.setHydrationSync(wanted)
                    else hydrationLauncher.launch(setOf(gateway.hydrationWritePermission))
                }
                PreferenceFeedbackRow(preferences, key, vm::retryPreference)
                if (on && !hasWriteAccess) {
                    TextButton(onClick = { hydrationLauncher.launch(setOf(gateway.hydrationWritePermission)) }) {
                        Text("Restore hydration write access")
                    }
                }
            }
        }
        item {
            SettingsSection("Share with Claude", separated = false) {
                // HX-01: each kind is off until I turn it on; Claude reads it only when it asks.
                SettingsInfoNote("Optional health summaries may be sent to Anthropic (Claude) when your chat question needs them. Dashboard reads do not enable AI sharing.")
                SettingsDisclosure("Manage AI health access", sharingExpanded) { sharingExpanded = !sharingExpanded }
                if (sharingExpanded) HealthKind.entries.forEach { kind ->
                    val permission = gateway.permission(kind)
                    val on = settings?.sharedKinds?.contains(kind) == true && permission in permissions
                    val key = HealthSwitchPreference.shared(kind)
                    HealthSwitch(kind.label, on, enabled = settings != null && preferences.canEdit(key)) { wanted ->
                        if (wanted) consentKind = kind else vm.setShared(kind, false)
                    }
                    PreferenceFeedbackRow(preferences, key, vm::retryPreference)
                }
                if (sharingExpanded && settings?.sharedKinds.orEmpty().isNotEmpty()) Text(
                    "Turning a kind off stops new lookups for Claude. Use Health Connect to remove the read permission.",
                    color = colors.muted, style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun HealthSwitch(
    label: String, on: Boolean, enabled: Boolean, paused: Boolean = false, onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            if (paused) {
                Text("Paused · permission needed", color = LocalAhaarlyColors.current.warning,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        Switch(checked = on, onCheckedChange = null, enabled = enabled)
    }
}
