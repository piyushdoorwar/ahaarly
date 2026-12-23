package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** PR-10: the dropdown uses one trailing inset and one touch target for the field. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> SelectField(
    label: String,
    value: T,
    options: List<Pair<T, String>>,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) = SelectField(label, value, options, modifier, enabled = true, onSelect = onSelect)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> SelectField(
    label: String,
    value: T,
    options: List<Pair<T, String>>,
    modifier: Modifier = Modifier,
    enabled: Boolean,
    onSelect: (T) -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    var expanded by remember { mutableStateOf(false) }
    val display = options.firstOrNull { it.first == value }?.second ?: options.firstOrNull()?.second.orEmpty()
    ExposedDropdownMenuBox(expanded = expanded && enabled, onExpandedChange = { if (enabled) expanded = it }, modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = display,
            onValueChange = {},
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled),
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            colors = ahaarlyOutlinedFieldColors(),
            label = { Text(label) },
            trailingIcon = {
                Box(Modifier.size(48.dp).padding(end = AhaarlySpacing.m), contentAlignment = Alignment.CenterEnd) {
                    Icon(painterResource(AppIcons.next), null, Modifier.size(20.dp).rotate(90f), tint = colors.muted)
                }
            },
        )
        ExposedDropdownMenu(
            expanded = expanded && enabled, onDismissRequest = { expanded = false },
            shape = MaterialTheme.shapes.medium, containerColor = colors.surface,
            tonalElevation = 0.dp, shadowElevation = 0.dp, border = BorderStroke(1.dp, colors.border),
        ) {
            options.forEach { (key, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    // LK-95 / UC-16: the current option shows a check mark, not only a tint.
                    trailingIcon = if (key == value) ({
                        Icon(painterResource(AppIcons.check), null, Modifier.size(20.dp), tint = colors.accent)
                    }) else null,
                    enabled = enabled,
                    modifier = Modifier.semantics { selected = key == value },
                    onClick = {
                        expanded = false
                        onSelect(key)
                    },
                )
            }
        }
    }
}
