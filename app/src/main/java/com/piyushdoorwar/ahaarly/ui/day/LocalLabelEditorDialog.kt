package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.core.chat.LocalLabelEntry
import com.piyushdoorwar.ahaarly.core.chat.QuickItem

/** LR-05: identity and intake are editable; nutrition remains from the accepted label. */
@Composable
internal fun LocalLabelEditorDialog(editor: DayViewModel.LabelEditorState, busy: Boolean, error: String?,
    onClose: () -> Unit, onReview: (String, String) -> Unit) {
    var name by rememberSaveable(editor.id) { mutableStateOf(editor.fields.name) }
    var amount by rememberSaveable(editor.id) { mutableStateOf(editor.fields.amount) }
    val validation = LocalLabelEntry.validateReview(name, amount, editor.evidence.reading)
    val issue = validation.issue
    val food = validation.read?.items?.singleOrNull() as? QuickItem.Food
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Read from label") },
        text = {
            // LK-47: long labels and enlarged text scroll inside the form, keeping
            // the review and cancel actions in the dialog's separate action area.
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                Text(if (editor.fields.catalogNamed) "Product name from catalog. Nutrition from your photo."
                    else "Nutrition from your photo. Enter the product name.")
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), enabled = !busy,
                    colors = ahaarlyOutlinedFieldColors(), label = { Text("Product name") }, singleLine = true,
                    isError = issue == LocalLabelEntry.ReviewIssue.NAME_REQUIRED || issue == LocalLabelEntry.ReviewIssue.NAME_INVALID)
                OutlinedTextField(amount, { amount = it }, Modifier.fillMaxWidth(), enabled = !busy,
                    colors = ahaarlyOutlinedFieldColors(), label = { Text("Amount consumed (${editor.fields.unit})") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = issue == LocalLabelEntry.ReviewIssue.AMOUNT_INVALID || issue == LocalLabelEntry.ReviewIssue.NUTRITION_RANGE)
                if (food != null) Text("${com.piyushdoorwar.ahaarly.core.model.displayAmount(food.values.getValue("kcal"))} kcal for this amount")
                else issue?.let { Text(it.message) }
                error?.let { Text(it) }
                Text("Review the nutrition before saving. Nothing is logged yet.")
            }
        },
        confirmButton = { TextButton(enabled = !busy && validation.read != null,
            modifier = Modifier.semantics { if (!busy && issue != null) stateDescription = issue.message },
            onClick = { onReview(name, amount) }) { Text(if (busy) "Preparing…" else "Review nutrition") } },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Cancel") } },
    )
}
