package com.piyushdoorwar.ahaarly.ui.barcode

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine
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
internal fun WebSourceLink(url: String?, enabled: Boolean = true) {
    val handler = LocalUriHandler.current
    var failed by remember(url) { mutableStateOf(false) }
    if (url != null && isHttpsFoodSource(url)) {
        Text(url)
        TextButton(enabled = enabled, onClick = {
            failed = runCatching { handler.openUri(url) }.isFailure
        }) { Text(if (failed) "Retry opening source" else "Open source page") }
        if (failed) Text("Couldn't open the source page. Try again.", color = LocalAhaarlyColors.current.danger,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

/** SC-07/08: no sharing by default from a web result until explicitly confirmed. */
@Composable
internal fun WebContributionReview(food: MyFood, onBack: () -> Unit, busy: Boolean = false,
    saveError: String? = null, onSave: (CatalogDraftSubmission?) -> Unit) {
    var attemptedSave by remember(food) { mutableStateOf(false) }
    var pending by remember(food) { mutableStateOf<WebSaveChoice?>(null) }
    val app = LocalContext.current.applicationContext as AhaarlyApp
    val settings by app.container.settings.values.collectAsStateWithLifecycle(initialValue = null)
    val draft = app.container.versionName?.let { CatalogDraftSubmission.fromWeb(food, it) }
    val feedback = webReviewFeedback(settings != null, settings?.shareCatalogProducts == true,
        settings?.account != null, draft != null, pending, busy)
    LaunchedEffect(busy, pending) {
        if (!busy) pending = null
    }
    fun submit(choice: WebSaveChoice) {
        if (busy || pending != null || choice == WebSaveChoice.SHARE && !feedback.canShare) return
        pending = choice
        attemptedSave = true
        onSave(if (choice == WebSaveChoice.SHARE) draft else null)
    }
    AlertDialog(onDismissRequest = { if (feedback.enabled) onBack() }, title = { Text("Confirm web product") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Text("Check the source page shows the exact barcode, pack and nutrition values. Web results may be outdated or wrong.")
            WebSourceLink(food.sourceUrl, enabled = feedback.enabled)
            if (feedback.canShare) Text("Save and share sends only the product details, barcode, nutrition and source URL for review. No photos or food log. You can turn sharing off in Settings.")
            else feedback.unavailable?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            feedback.progress?.let { ActivityStatusLine(it, ActivityStatus.RUNNING) }
            if (attemptedSave && feedback.enabled && saveError != null)
                ActivityStatusLine(saveError, ActivityStatus.FAILED)
        } }, confirmButton = {
            if (feedback.canShare) TextButton(enabled = feedback.enabled, onClick = { submit(WebSaveChoice.SHARE) }) { Text("Save and share") }
            else TextButton(enabled = feedback.enabled, onClick = { submit(WebSaveChoice.LOCAL) }) { Text("Save locally") }
        }, dismissButton = {
            Column {
                if (feedback.canShare) TextButton(enabled = feedback.enabled, onClick = { submit(WebSaveChoice.LOCAL) }) { Text("Save locally") }
                TextButton(enabled = feedback.enabled, onClick = onBack) { Text("Back to review") }
            }
        })
}
