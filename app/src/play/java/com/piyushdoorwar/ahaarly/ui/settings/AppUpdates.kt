package com.piyushdoorwar.ahaarly.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateCopy
import com.piyushdoorwar.ahaarly.ui.components.RefreshActionIcon
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel

/**
 * UP-14 5: the Version row with its status and a refresh icon that asks Play. No automatic-check
 * switch, because the check reads Play on the phone and sends no data to Ahaarly. A newer version
 * found here opens the Update Ahaarly screen in place of the app.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun AppUpdates(updates: UpdateViewModel, openIntent: (Intent) -> Unit) {
    val status by updates.status.collectAsStateWithLifecycle()
    val checking by updates.checking.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Version ${updates.version}", style = MaterialTheme.typography.labelLarge)
            status?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium,
                    color = if (it == PlayUpdateCopy.CHECK_FAILED) colors.warning else colors.muted)
            }
        }
        RefreshActionIcon("Check for updates", "Checking for updates", checking,
            tint = colors.muted, onClick = updates::checkManually)
    }
}
