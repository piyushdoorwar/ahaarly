package com.piyushdoorwar.ahaarly.ui.barcode

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.components.rememberModalEntryFocus
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** SC-19: one optional, dismissible action row; does not gate review or save. */
@Composable
internal fun BarcodeNudgeLine(label: String, enabled: Boolean, onScan: () -> Unit, onDismiss: () -> Unit,
    scanModifier: Modifier = Modifier) {
    Row(Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.s), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        TextButton(enabled = enabled, onClick = onScan, modifier = scanModifier) { Text(label) }
        Text("For next time", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
            color = LocalAhaarlyColors.current.muted)
        TextButton(enabled = enabled, onClick = onDismiss) { Text("Not now") }
    }
}

/** Scan/enter only: no lookup, no product substitution, no network write. */
@Composable
internal fun BarcodeAssociationSheet(label: String, onClose: () -> Unit,
    onConfirm: (String, (Boolean) -> Unit) -> Unit,
    startScanning: Boolean = true, change: Boolean = false) {
    var scanning by rememberSaveable { mutableStateOf(startScanning) }
    var input by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf(false) }
    var busy by androidx.compose.runtime.remember { mutableStateOf(false) }
    if (scanning) {
        BarcodeScannerSheet(onClose, onManual = { scanning = false }, onResult = { code ->
            input = code; error = false; scanning = false
        })
        return
    }
    val code = canonicalBarcode(input)
    val entryIssue = barcodeEntryIssue(input)
    BackHandler(enabled = busy) {}
    AlertDialog(onDismissRequest = { if (!busy) onClose() }, title = { Text(if (change) "Change barcode" else "Attach barcode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Text("Confirm that this barcode belongs to " + label + ". Existing nutrition values will not change.")
                val entryFocus = if (!busy) rememberModalEntryFocus() else null
                OutlinedTextField(input, { input = it; error = false },
                    Modifier.fillMaxWidth().then(entryFocus?.let { Modifier.focusRequester(it) } ?: Modifier),
                    colors = ahaarlyOutlinedFieldColors(), label = { Text("Barcode number") }, singleLine = true, enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = input.isNotBlank() && code == null,
                    // LK-27: the reason Confirm barcode is off, from the same check that enables it.
                    supportingText = if (entryIssue != null && !busy) {
                        { Text(entryIssue, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    } else null)
                TextButton(enabled = !busy, onClick = { scanning = true }) { Text("Scan again") }
                if (error) Text("Couldn't ${if (change) "change to" else "attach"} this barcode. It may already belong to another saved food, or the food changed.",
                    color = LocalAhaarlyColors.current.warning)
            }
        }, confirmButton = {
            TextButton(enabled = code != null && !busy,
                modifier = Modifier.semantics { if (!busy) entryIssue?.let { stateDescription = it } }, onClick = {
                if (!busy && code != null) {
                    busy = true
                    onConfirm(code) { attached -> busy = false; error = !attached }
                }
            }) { Text("Confirm barcode") }
        }, dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Cancel") } })
}
