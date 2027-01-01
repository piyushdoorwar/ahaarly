package com.piyushdoorwar.ahaarly.ui.plan

import com.piyushdoorwar.ahaarly.ui.components.LimitedTextField
import com.piyushdoorwar.ahaarly.core.text.TextLimit
import com.piyushdoorwar.ahaarly.ui.components.FormSheet
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import com.piyushdoorwar.ahaarly.ui.components.AhaarlyFilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.util.Locale

private fun kcal(value: Double) = String.format(Locale.US, "%,d", Math.round(value))

/** MP-76: portion text and an amount, with the resulting calories and protein shown. */
@Composable
internal fun EditItemDialog(item: com.piyushdoorwar.ahaarly.core.chat.PlannedItem, onDismiss: () -> Unit,
                           onRemove: () -> Unit, onSave: (String, Double) -> Unit) {
    val colors = LocalAhaarlyColors.current
    var portion by rememberSaveable(item.name, item.portion) { mutableStateOf(item.portion) }
    var scale by rememberSaveable(item.name, item.portion) { mutableStateOf(1.0) }
    FormSheet(onDismissRequest = onDismiss, title = { com.piyushdoorwar.ahaarly.ui.components.EditorTitle(item.name, item.name, onRemove) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                LimitedTextField(portion, { portion = it }, Modifier.fillMaxWidth(),
                    limit = TextLimit.PORTION, label = { Text("Portion") }, singleLine = true)
                Text("Amount", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
                    com.piyushdoorwar.ahaarly.core.plan.PlanEdit.scales.forEach { option ->
                        AhaarlyFilterChip(selected = scale == option, onClick = { scale = option },
                            label = { ChipLabel(com.piyushdoorwar.ahaarly.core.plan.PlanEdit.scaleLabel(option)) })
                    }
                }
                Text("${kcal(item.calories * scale)} kcal · ${kcal(item.protein * scale)} g protein",
                    style = MaterialTheme.typography.bodyMedium, color = colors.ink)
            }
        },
        confirmButton = { PrimaryButton(onClick = { onSave(portion, scale) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

