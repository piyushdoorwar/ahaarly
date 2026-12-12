package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.chat.LocalLabelEntry
import com.piyushdoorwar.ahaarly.core.chat.QuickItem

/** LR-05: identity and intake are editable; nutrition remains from the accepted label. */
@Composable
internal fun LocalLabelEditorDialog(editor: DayViewModel.LabelEditorState, busy: Boolean, error: String?,
    onClose: () -> Unit, onReview: (String, String) -> Unit) {
    var name by rememberSaveable(editor.id) { mutableStateOf(editor.fields.name) }
    var amount by rememberSaveable(editor.id) { mutableStateOf(editor.fields.amount) }
    val read = LocalLabelEntry.review(name, amount, editor.evidence.reading)
    val food = read?.items?.singleOrNull() as? QuickItem.Food
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Read from label") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (editor.fields.catalogNamed) "Product name from catalog. Nutrition from your photo."
                    else "Nutrition from your photo. Enter the product name.")
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), enabled = !busy,
                    label = { Text("Product name") }, singleLine = true)
                OutlinedTextField(amount, { amount = it }, Modifier.fillMaxWidth(), enabled = !busy,
                    label = { Text("Amount consumed (${editor.fields.unit})") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (food != null) Text("${com.piyushdoorwar.ahaarly.core.model.displayAmount(food.values.getValue("kcal"))} kcal for this amount")
                else Text("Enter a valid name and amount to continue.")
                error?.let { Text(it) }
                Text("Review the nutrition before saving. Nothing is logged yet.")
            }
        },
        confirmButton = { TextButton(enabled = !busy && read != null,
            onClick = { onReview(name, amount) }) { Text(if (busy) "Preparing…" else "Review nutrition") } },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Cancel") } },
    )
}
