package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.piyushdoorwar.ahaarly.core.text.TextLimit

internal const val SHORTENED = "Shortened to fit."

/** QR-07: what a field does with typed or pasted text; a paste that was cut says so in the message bar. */
@Composable
internal fun limited(value: String, limit: Int, lines: Boolean = false, onValueChange: (String) -> Unit): (String) -> Unit {
    val messages = LocalMessages.current
    return { typed ->
        val change = TextLimit.change(value, typed, limit, lines)
        if (change.shortened) messages?.show(SHORTENED)
        if (change.text != value || typed != value) onValueChange(change.text)
    }
}

/** QR-07: a text field with a limit, and a counter for its last tenth. */
@Composable
internal fun LimitedTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, limit: Int, enabled: Boolean = true,
    label: (@Composable () -> Unit)? = null, placeholder: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false, minLines: Int = 1, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, isError: Boolean = false,
    supportingText: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val counter = TextLimit.counter(value.length, limit)
    OutlinedTextField(value, limited(value, limit, lines = !singleLine, onValueChange), modifier, enabled = enabled, label = label,
        placeholder = placeholder, trailingIcon = trailingIcon, singleLine = singleLine, minLines = minLines, maxLines = maxLines,
        isError = isError, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, colors = ahaarlyOutlinedFieldColors(),
        supportingText = if (supportingText == null && counter == null) null else ({
            Column {
                supportingText?.invoke()
                counter?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            }
        }))
}
