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
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.chat.ChoiceQuestion
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A question Claude asked in [message], with the tool call it belongs to. */
internal data class AskedChoice(val toolId: String, val question: ChoiceQuestion)

/** How a choice card was answered: still open, by selection, or by a typed message. */
internal sealed interface ChoiceState {
    data object Open : ChoiceState
    data class Selected(val values: List<String>) : ChoiceState
    data object Typed : ChoiceState
}

internal fun askedChoice(message: ChatMessage): AskedChoice? {
    if (message.role != "assistant") return null
    val blocks = runCatching { Json.parseToJsonElement(message.api_content) as? JsonArray }.getOrNull() ?: return null
    val call = blocks.map { it.jsonObject }.firstOrNull {
        it["type"]?.jsonPrimitive?.content == "tool_use" && it["name"]?.jsonPrimitive?.content == ChoiceQuestion.TOOL
    } ?: return null
    val question = runCatching { ChoiceQuestion.parse(call.getValue("input").toString()) }.getOrNull() ?: return null
    return AskedChoice(call.getValue("id").jsonPrimitive.content, question)
}

/** SK-45: the answer is the tool result in a later user message; any later message closes the card. */
internal fun choiceState(messages: List<ChatMessage>, index: Int, toolId: String): ChoiceState {
    val later = messages.drop(index + 1).filter { it.role == "user" }
    if (later.isEmpty()) return ChoiceState.Open
    for (message in later) {
        val blocks = runCatching { Json.parseToJsonElement(message.api_content) as? JsonArray }.getOrNull() ?: continue
        val result = blocks.map { it.jsonObject }.firstOrNull {
            it["type"]?.jsonPrimitive?.content == "tool_result" && it["tool_use_id"]?.jsonPrimitive?.content == toolId
        } ?: continue
        val content = result["content"]?.jsonPrimitive?.content.orEmpty()
        return ChoiceQuestion.selected(content)?.let { ChoiceState.Selected(it) } ?: ChoiceState.Typed
    }
    return ChoiceState.Typed
}

/** SK-43: radio buttons for one answer, checkboxes for several; Send once something is chosen. */
@Composable
internal fun ChoiceCard(
    asked: AskedChoice,
    state: ChoiceState,
    enabled: Boolean,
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
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                        Text(option.label, Modifier.padding(start = 12.dp), color = if (canChange || selected) colors.body else colors.muted)
                    }
                }
            }
            when (state) {
                ChoiceState.Open -> {
                    Text("Or type a different answer below.", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                    Button(
                        enabled = enabled && chosen.isNotEmpty(),
                        shape = MaterialTheme.shapes.medium,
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
