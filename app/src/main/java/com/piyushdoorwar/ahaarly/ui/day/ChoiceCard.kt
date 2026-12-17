package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.chat.AskedChoice
import com.piyushdoorwar.ahaarly.core.chat.ChoiceState
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** SK-45: include the card in the assistant message's Copy and Share actions. */
@Composable
internal fun ChoiceMessage(
    at: Long, text: String?, asked: AskedChoice, state: ChoiceState, enabled: Boolean, onOther: () -> Unit,
    onSend: (labels: List<String>, values: List<String>) -> Unit,
    showTime: Boolean = true,
    onReport: (() -> Unit)? = null,
) {
    val copy = listOfNotNull(text?.takeIf(String::isNotBlank)?.let(::readableMarkdown), asked.question.readableText())
        .joinToString("\n\n")
    MessageWithActions(at, copy, showTime = showTime, onReport = onReport) {
        Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            if (!text.isNullOrBlank()) ChatMarkdown(text)
            ChoiceCard(asked, state, enabled, onOther, onSend)
        }
    }
}

/** LK-27 / SK-43: keep the visible reason and Send eligibility in the same gate. */
internal fun choiceSendReason(enabled: Boolean, multi: Boolean, hasSelection: Boolean): String? = when {
    !enabled -> "Wait for the current action to finish."
    hasSelection -> null
    multi -> "Select at least one option."
    else -> "Select an option to continue."
}

/** SK-43: radio buttons for one answer, checkboxes for several; Send once something is chosen. */
@Composable
private fun ChoiceCard(
    asked: AskedChoice,
    state: ChoiceState,
    enabled: Boolean,
    onOther: () -> Unit,
    onSend: (labels: List<String>, values: List<String>) -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val question = asked.question
    val answered = state !is ChoiceState.Open
    val fixed = (state as? ChoiceState.Selected)?.values.orEmpty().toSet()
    var chosen by remember(asked.toolId) { mutableStateOf(emptySet<String>()) }
    val shown = if (answered) fixed else chosen
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface,
        border = BorderStroke(1.dp, colors.border)) {
        Column(Modifier.padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            Text(question.question, style = MaterialTheme.typography.titleSmall)
            Column(Modifier.selectableGroup()) {
                question.options.forEach { option ->
                    val selected = option.value in shown
                    val canChange = enabled && !answered
                    val rowModifier = if (question.multi) {
                        Modifier.toggleable(selected, enabled = canChange, role = Role.Checkbox) { on ->
                            chosen = if (on) chosen + option.value else chosen - option.value
                        }
                    } else {
                        Modifier.selectable(selected, enabled = canChange, role = Role.RadioButton) { chosen = setOf(option.value) }
                    }
                    Row(rowModifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (question.multi) Checkbox(selected, onCheckedChange = null, enabled = canChange)
                        else RadioButton(selected, onClick = null, enabled = canChange)
                        Text(option.label, Modifier.padding(start = AhaarlySpacing.m), color = if (canChange || selected) colors.body else colors.muted)
                    }
                }
            }
            when (state) {
                ChoiceState.Open -> {
                    TextButton(onClick = onOther, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) { Text("Other") }
                    val reason = choiceSendReason(enabled, question.multi, chosen.isNotEmpty())
                    reason?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
                    // UC-02: the one primary style for Send.
                    PrimaryButton(
                        enabled = reason == null,
                        modifier = Modifier.semantics { reason?.let { stateDescription = it } },
                        onClick = {
                            val picked = question.options.filter { it.value in chosen }
                            onSend(picked.map { it.label }, picked.map { it.value })
                        },
                    ) { Text("Send") }
                }
                ChoiceState.Typed -> Text("Answered in chat", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                is ChoiceState.Selected -> Unit
            }
        }
    }
}
