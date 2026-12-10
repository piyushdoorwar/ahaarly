package com.piyushdoorwar.ahaarly.ui.settings

import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel

/** UP-09: version information only; no self-update controls. */
@Composable
internal fun AppUpdates(updates: UpdateViewModel, openIntent: (Intent) -> Unit) {
    val about by updates.about.collectAsStateWithLifecycle()
    Text("Version ${about.version}", style = MaterialTheme.typography.labelLarge)
}
