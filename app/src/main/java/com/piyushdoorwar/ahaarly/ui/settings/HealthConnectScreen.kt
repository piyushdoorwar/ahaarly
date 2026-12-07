package com.piyushdoorwar.ahaarly.ui.settings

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.ui.dashboard.DashboardViewModel
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
internal fun HealthConnectScreen(
    vm: SettingsViewModel, dashboard: DashboardViewModel, onBack: () -> Unit, openIntent: (Intent) -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val permissions by vm.permissions.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val gateway = vm.gateway
    val available = gateway.availability() == HealthConnectGateway.Availability.AVAILABLE
    val mayRead = gateway.readPermission in permissions
    val mayWrite = gateway.writePermission in permissions
    var manageError by rememberSaveable { mutableStateOf(false) }

    val nutritionLauncher = rememberLauncherForActivityResult(gateway.permissionContract()) { vm.refreshPermissions() }
    var pendingSource by rememberSaveable { mutableStateOf<DashboardSource?>(null) }
    val dashboardLauncher = rememberLauncherForActivityResult(gateway.permissionContract()) { granted ->
        pendingSource?.let { source ->
            if (gateway.dashboardPermission(source) in granted) dashboard.setSource(source, true)
        }
        pendingSource = null
        vm.refreshPermissions()
    }
    fun requestSource(source: DashboardSource) {
        pendingSource = source
        dashboardLauncher.launch(setOf(gateway.dashboardPermission(source)))
    }

    val hydrationLauncher = rememberLauncherForActivityResult(gateway.permissionContract()) { granted ->
        if (gateway.hydrationWritePermission in granted) dashboard.setSync(true)
        vm.refreshPermissions()
    }
    var pendingKind by rememberSaveable { mutableStateOf<HealthKind?>(null) }
    val kindLauncher = rememberLauncherForActivityResult(gateway.permissionContract()) { granted ->
        pendingKind?.let { kind -> if (gateway.permission(kind) in granted) vm.setShared(kind, true) }
        pendingKind = null
        vm.refreshPermissions()
    }
    val historyLauncher = rememberLauncherForActivityResult(gateway.permissionContract()) { granted ->
        vm.setOlderHistory(gateway.historyPermission in granted)
        vm.refreshPermissions()
    }

    SettingsPage("Health Connect", onBack) {
        if (!available) {
            item { Text("Health Connect is unavailable on this device.", color = colors.muted) }
            return@SettingsPage
        }

        item {
            SettingsSection("Nutrition permissions", separated = false) {
                Text(
                    when {
                        mayRead && mayWrite -> "Ahaarly can save and read nutrition records."
                        mayWrite -> "Ahaarly can save nutrition records. Read access is off."
                        mayRead -> "Ahaarly can read nutrition records. Write access is off."
                        else -> "Nutrition read and write access is off."
                    },
                    color = colors.muted, style = MaterialTheme.typography.bodyMedium,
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
            SettingsSection("Dashboard data") {
                DashboardSource.entries.forEach { source ->
                    val (label, reconnectLabel) = when (source) {
                        DashboardSource.NUTRITION -> "Nutrition from other apps" to "Reconnect nutrition"
                        DashboardSource.HYDRATION -> "Drinks from other apps" to "Reconnect drinks"
                        DashboardSource.STEPS -> "Steps" to "Reconnect steps"
                    }
                    val granted = gateway.dashboardPermission(source) in permissions
                    val on = source in settings?.dashboardSources.orEmpty()
                    HealthSwitch(label, on, enabled = settings != null, paused = on && !granted) { wanted ->
                        if (!wanted || granted) dashboard.setSource(source, wanted)
                        else requestSource(source)
                    }
                    if (on && !granted) {
                        TextButton(onClick = { requestSource(source) }) { Text(reconnectLabel) }
                    }
                }
            }
        }
        item {
            SettingsSection("Drink sync") {
                val hasWriteAccess = gateway.hydrationWritePermission in permissions
                val on = settings?.hydrationSync == true
                HealthSwitch("Sync logged drinks", on, enabled = settings != null, paused = on && !hasWriteAccess) { wanted ->
                    if (!wanted || hasWriteAccess) dashboard.setSync(wanted)
                    else hydrationLauncher.launch(setOf(gateway.hydrationWritePermission))
                }
                if (on && !hasWriteAccess) {
                    TextButton(onClick = { hydrationLauncher.launch(setOf(gateway.hydrationWritePermission)) }) {
                        Text("Restore hydration write access")
                    }
                }
            }
        }
        item {
            SettingsSection("Claude access") {
                // HX-01: each kind is off until I turn it on; Claude reads it only when it asks.
                Text(
                    "Let Claude read these when a question needs them, such as planning meals around your activity.",
                    color = colors.muted, style = MaterialTheme.typography.bodyMedium,
                )
                HealthKind.entries.forEach { kind ->
                    val permission = gateway.permission(kind)
                    val on = settings?.sharedKinds?.contains(kind) == true && permission in permissions
                    HealthSwitch(kind.label, on, enabled = settings != null) { wanted ->
                        when {
                            !wanted -> vm.setShared(kind, false)
                            permission in permissions -> vm.setShared(kind, true)
                            else -> {
                                pendingKind = kind
                                kindLauncher.launch(setOf(permission))
                            }
                        }
                    }
                }
                if (settings?.sharedKinds.orEmpty().isNotEmpty()) Text(
                    "Turning a kind off stops Claude reading it. To remove the permission itself, use Health Connect.",
                    color = colors.muted, style = MaterialTheme.typography.bodySmall,
                )
                if (gateway.supportsOlderHistory()) {
                    val granted = gateway.historyPermission in permissions
                    val on = settings?.olderHistory == true && granted
                    val hasReadPermission = mayRead || HealthKind.entries.any { gateway.permission(it) in permissions }
                    HealthSwitch("Older history", on, enabled = settings != null && (on || hasReadPermission)) { wanted ->
                        if (wanted && !granted) historyLauncher.launch(setOf(gateway.historyPermission))
                        else vm.setOlderHistory(wanted)
                    }
                    Text(
                        if (hasReadPermission || on) "Read earlier nutrition records and shared body and activity data."
                        else "Allow nutrition or a body and activity read first.",
                        color = colors.muted, style = MaterialTheme.typography.bodySmall,
                    )
                }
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
