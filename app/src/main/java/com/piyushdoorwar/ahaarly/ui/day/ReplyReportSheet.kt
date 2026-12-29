package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.chat.ReplyReportPayload
import com.piyushdoorwar.ahaarly.core.chat.ReplyReportReasons
import com.piyushdoorwar.ahaarly.core.chat.sendBlocker
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.util.UUID
import kotlinx.coroutines.launch

internal const val REPORT_MARKER = "reported_ai_reply"
internal data class ReportTarget(val messageId: String, val text: String, val model: String?, val promptVersion: String?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReplyReportSheet(target: ReportTarget, appVersion: String, onDismiss: () -> Unit,
    submit: suspend (ReplyReportPayload) -> String?) {
    val colors = LocalAhaarlyColors.current
    val scope = rememberCoroutineScope()
    var reason by rememberSaveable(target.messageId) { mutableStateOf("") }
    var comment by rememberSaveable(target.messageId) { mutableStateOf("") }
    var id by rememberSaveable(target.messageId) { mutableStateOf(UUID.randomUUID().toString()) }
    var busy by remember { mutableStateOf(false) }
    var attempted by rememberSaveable(target.messageId) { mutableStateOf(false) }
    var error by rememberSaveable(target.messageId) { mutableStateOf<String?>(null) }
    val payload = ReplyReportPayload(id, target.text, reason, comment.takeIf(String::isNotBlank), target.model, target.promptVersion, appVersion)
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface, contentColor = colors.ink) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(AhaarlySpacing.l),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Text("Report AI reply", style = MaterialTheme.typography.titleLarge)
            Text("Choose one reason. Nothing is sent until you tap Send report.")
            ReplyReportReasons.forEach { (value, label) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(reason == value, enabled = !busy, role = Role.RadioButton) {
                        if (reason != value && attempted) { id = UUID.randomUUID().toString(); attempted = false }
                        reason = value
                    }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = reason == value, onClick = null, enabled = !busy)
                    Text(label, Modifier.padding(start = AhaarlySpacing.s))
                }
            }
            OutlinedTextField(value = comment, onValueChange = com.piyushdoorwar.ahaarly.ui.components.limited(comment, com.piyushdoorwar.ahaarly.core.text.TextLimit.COMMENT, lines = true) {
                if (comment != it && attempted) { id = UUID.randomUUID().toString(); attempted = false }
                comment = it
            }, enabled = !busy, colors = ahaarlyOutlinedFieldColors(), label = { Text("Comment (optional)") },
                supportingText = { Text("${comment.length}/500") }, modifier = Modifier.fillMaxWidth())
            Text("Exactly what will be sent", style = MaterialTheme.typography.titleMedium)
            Text(payload.reply)
            Text("Reason: ${ReplyReportReasons[reason] ?: "Not selected"}")
            Text("Comment: ${payload.comment ?: "None"}")
            Text("Model: ${payload.model ?: "Unknown"}\nPrompt version: ${payload.promptVersion ?: "Unknown"}\nApp version: ${payload.appVersion}\nReport reference: ${payload.id}")
            Text("Your signed-in account is linked until review. No other messages, photos or API key are sent.",
                style = MaterialTheme.typography.bodySmall, color = colors.muted)
            val blocker = payload.sendBlocker()
            // LK-27: the reason sits beside Send report and is read as its state.
            if (!busy) blocker?.let { Text(it, color = colors.warning, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            error?.let { Text(it, color = colors.warning) }
            PrimaryButton(enabled = !busy && blocker == null,
                modifier = Modifier.semantics { if (!busy) blocker?.let { stateDescription = it } }, onClick = {
                busy = true; attempted = true; error = null
                scope.launch {
                    val result = submit(payload)
                    busy = false
                    if (result == null) onDismiss() else error = result
                }
            }) { Text(if (busy) "Sending…" else "Send report") }
            TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") }
        }
    }
}
