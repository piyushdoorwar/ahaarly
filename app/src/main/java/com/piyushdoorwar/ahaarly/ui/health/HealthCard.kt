package com.piyushdoorwar.ahaarly.ui.health

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway.Availability
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** HC-03, HC-04 and the M1 test write. */
@Composable
fun HealthCard(vm: HealthViewModel, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    val state by vm.state.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(vm.gateway.permissionContract(), vm::onPermissionResult)
    val primary = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Health Connect", style = MaterialTheme.typography.titleMedium, color = colors.ink)
            when {
                state.availability == Availability.NEEDS_UPDATE -> Text(
                    "Health Connect needs an update before Ahaarly can use it.",
                    style = MaterialTheme.typography.bodyMedium, color = colors.muted,
                )
                state.availability == Availability.UNAVAILABLE -> Text(
                    "Health Connect is not available on this phone. Logging still works; nothing is synced.",
                    style = MaterialTheme.typography.bodyMedium, color = colors.muted,
                )
                !state.granted -> {
                    Text(
                        "Ahaarly writes the food you confirm to Health Connect as nutrition. It only writes, and never reads your health data.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.muted,
                    )
                    Button(onClick = { launcher.launch(vm.gateway.permissions) }, colors = primary, shape = MaterialTheme.shapes.medium) {
                        Text("Allow Health Connect")
                    }
                }
                else -> {
                    Text("Connected. Ahaarly can write nutrition.", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                    Button(onClick = vm::writeTestRecord, enabled = !state.busy, colors = primary, shape = MaterialTheme.shapes.medium) {
                        Text("Write test record")
                    }
                }
            }
            state.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.body) }
        }
    }
}
