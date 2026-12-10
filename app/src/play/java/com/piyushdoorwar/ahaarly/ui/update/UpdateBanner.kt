package com.piyushdoorwar.ahaarly.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.update.UpdateRequirement

/** UP-09: no automatic update banner in the Play distribution. */
@Composable
fun UpdateBanner(
    state: UpdateUiState, onUpdate: () -> Unit, onLater: (() -> Unit)?,
    onOpenPermission: () -> Unit, modifier: Modifier = Modifier, requiredFor: String? = null,
) = Unit

/** UP-10: a server-required update takes Play users to the store, never the APK installer. */
@Composable
fun UpdateRequiredNotice(updates: UpdateViewModel, requirement: UpdateRequirement, detail: String) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Update required", style = MaterialTheme.typography.titleMedium)
        Text(detail, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { context.startActivity(updates.playStoreIntent()) }) { Text("Open Google Play") }
    }
}
