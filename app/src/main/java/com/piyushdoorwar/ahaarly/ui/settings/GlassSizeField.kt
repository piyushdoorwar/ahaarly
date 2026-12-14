package com.piyushdoorwar.ahaarly.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
internal fun GlassSizeField(value: Double, onSave: (Double) -> Unit) =
    GlassSizeField(value, onSave, enabled = true)

@Composable
internal fun GlassSizeField(value: Double, onSave: (Double) -> Unit, enabled: Boolean) {
    var custom by remember { mutableStateOf(false) }
    var text by remember(value) { mutableStateOf(value.toString()) }
    val colors = LocalAhaarlyColors.current
    Text("Glass size: ${displayAmount(value, "mL")} mL", style = MaterialTheme.typography.bodyLarge)
    Text("Used for entries like 1 glass water.", color = colors.muted, style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        listOf(200.0, 250.0, 300.0).forEach { size ->
            TextButton(onClick = { onSave(size) }, enabled = enabled) { Text("${size.toInt()} mL") }
        }
        TextButton(onClick = { text = value.toString(); custom = true }, enabled = enabled) { Text("Custom") }
    }
    if (custom) {
        val parsed = glassSizeInput(text)
        val issue = glassSizeIssue(parsed)
        AlertDialog(onDismissRequest = { custom = false }, title = { Text("Glass size (mL)") },
            text = { OutlinedTextField(text, { text = it }, label = { Text("Volume in mL") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
                isError = issue != null,
                colors = ahaarlyOutlinedFieldColors(),
                // LK-27: the reason Save is off, read with the field and on Save.
                supportingText = if (issue != null) {
                    { Text(issue, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                } else null) },
            confirmButton = { TextButton(enabled = enabled && issue == null,
                modifier = Modifier.semantics { issue?.let { stateDescription = it } }, onClick = {
                onSave(requireNotNull(parsed)); custom = false
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { custom = false }) { Text("Cancel") } })
    }
}

internal const val GLASS_SIZE_ISSUE = "Enter a glass size greater than 0 and at most 100,000 mL."

internal fun glassSizeInput(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

/** ST-20 / LK-27: one check explains and gates Save for a custom glass size (DH-10 limits). */
internal fun glassSizeIssue(parsed: Double?): String? = if (validDrinkMl(parsed)) null else GLASS_SIZE_ISSUE
