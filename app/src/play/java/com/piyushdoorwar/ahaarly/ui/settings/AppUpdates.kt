package com.piyushdoorwar.ahaarly.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateState
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.RefreshActionIcon
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import com.piyushdoorwar.ahaarly.ui.update.rememberPlayUpdateLauncher

/**
 * UP-13 5: the Version row with its status and a refresh icon that asks Play. No automatic-check
 * switch, because the check reads Play on the phone and sends no data to Ahaarly. Update uses the
 * same flow and state as the chat banner.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun AppUpdates(updates: UpdateViewModel, openIntent: (Intent) -> Unit) {
    val state by updates.state.collectAsStateWithLifecycle()
    val status by updates.status.collectAsStateWithLifecycle()
    val checking by updates.checking.collectAsStateWithLifecycle()
    val launcher = rememberPlayUpdateLauncher(updates)
    val colors = LocalAhaarlyColors.current
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Version ${updates.version}", style = MaterialTheme.typography.labelLarge)
                status?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium,
                        color = if (state is PlayUpdateState.Failed && !checking) colors.warning else colors.muted)
                }
            }
            RefreshActionIcon("Check for updates", "Checking for updates", checking,
                enabled = state !is PlayUpdateState.Downloading, tint = colors.muted, onClick = updates::checkManually)
        }
        when (val current = state) {
            is PlayUpdateState.Available -> PrimaryButton({ updates.update(launcher) }, Modifier.fillMaxWidth()) { Text("Update") }
            is PlayUpdateState.Failed -> PrimaryButton({ updates.update(launcher) }, Modifier.fillMaxWidth()) { Text("Try again") }
            is PlayUpdateState.Ready -> PrimaryButton(updates::restart, Modifier.fillMaxWidth()) { Text("Restart") }
            is PlayUpdateState.Downloading -> {
                val progress = current.progress
                if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            PlayUpdateState.Idle -> Unit
        }
    }
}
