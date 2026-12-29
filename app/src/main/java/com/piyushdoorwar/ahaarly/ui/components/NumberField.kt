package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion

/**
 * UC-31: the one field for an amount, nutrient, target, volume or body measure. Decimal keypad, the
 * unit at the end, and the value selected on focus so typing replaces it. Read what was typed with
 * [com.piyushdoorwar.ahaarly.core.format.NumberText].
 */
@Composable
internal fun NumberField(
    value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, unit: String? = null,
    enabled: Boolean = true, isError: Boolean = false, placeholder: String? = null, imeAction: ImeAction = ImeAction.Unspecified,
    supportingText: (@Composable () -> Unit)? = null,
) {
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    var focused by remember { mutableStateOf(false) }
    // A frame later, so the tap's own cursor does not undo the selection.
    LaunchedEffect(focused) {
        if (focused) {
            withFrameNanos { }
            field = field.copy(selection = TextRange(0, field.text.length))
        }
    }
    OutlinedTextField(
        field,
        { next ->
            val changed = next.text != field.text
            field = next
            if (changed) onValueChange(next.text)
        },
        // LK-106: an error under the field opens in place.
        modifier.animateContentSize(inPlaceMotion(AhaarlyMotion.SMALL)).onFocusChanged { focused = it.isFocused },
        label = { Text(label) }, placeholder = placeholder?.let { { Text(it) } }, singleLine = true,
        suffix = unit?.let { { Text(it) } }, enabled = enabled, isError = isError, supportingText = supportingText,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
        colors = ahaarlyOutlinedFieldColors(),
    )
}
