package com.piyushdoorwar.ahaarly.ui.barcode

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.isHttpsFoodSource

@Composable
internal fun WebSourceLink(url: String?) {
    val handler = LocalUriHandler.current
    if (url != null && isHttpsFoodSource(url)) {
        Text(url)
        TextButton(onClick = { runCatching { handler.openUri(url) } }) { Text("Open source page") }
    }
}

/** SC-07/08: no sharing by default from a web result until explicitly confirmed. */
@Composable
internal fun WebContributionReview(food: MyFood, onBack: () -> Unit, busy: Boolean = false,
    saveError: String? = null, onSave: (CatalogDraftSubmission?) -> Unit) {
    var attemptedSave by remember(food) { mutableStateOf(false) }
    val app = LocalContext.current.applicationContext as AhaarlyApp
    val settings by app.container.settings.values.collectAsStateWithLifecycle(initialValue = null)
    val draft = app.container.versionName?.let { CatalogDraftSubmission.fromWeb(food, it) }
    val canShare = settings?.let { it.shareCatalogProducts && it.account != null } == true && draft != null
    AlertDialog(onDismissRequest = { if (!busy) onBack() }, title = { Text("Confirm web product") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Check the source page shows the exact barcode, pack and nutrition values. Web results may be outdated or wrong.")
            WebSourceLink(food.sourceUrl)
            if (canShare) Text("Save and share sends only the product details, barcode, nutrition and source URL for review. No photos or food log. You can turn sharing off in Settings.")
            else Text("Save locally. Sharing is unavailable or disabled.")
            if (attemptedSave && busy) Text("Saving…")
            if (attemptedSave && !busy && saveError != null) Text(saveError, color = LocalAhaarlyColors.current.danger)
        } }, confirmButton = {
            if (canShare) TextButton(enabled = !busy, onClick = { attemptedSave = true; onSave(draft) }) { Text("Save and share") }
            else TextButton(enabled = !busy, onClick = { attemptedSave = true; onSave(null) }) { Text("Save locally") }
        }, dismissButton = {
            Column {
                if (canShare) TextButton(enabled = !busy, onClick = { attemptedSave = true; onSave(null) }) { Text("Save locally") }
                TextButton(enabled = !busy, onClick = onBack) { Text("Back to review") }
            }
        })
}
