package com.piyushdoorwar.ahaarly.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel

/** UP-12: Settings > About keeps the Version row; there is no update check in the site APK. */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun AppUpdates(updates: UpdateViewModel, openIntent: (Intent) -> Unit) {
    Text("Version ${updates.version}", Modifier.fillMaxWidth().heightIn(min = 48.dp),
        style = MaterialTheme.typography.labelLarge)
}
