package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.FoodInitialTile
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.foods.number
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalDate

/** MP-70: the two + menu actions that log food with no AI call. */
internal enum class ChosenFoodStart { SAVED, MANUAL }

/**
 * MP-70/MP-73: Select food (picker, then amount) or Enter manually (food editor). Finishing either
 * adds a local chat turn whose proposal card is the review; nothing reaches Health Connect here.
 */
@Composable
internal fun ChosenFoodFlow(
    start: ChosenFoodStart, day: LocalDate, foods: List<FoodReference>, vm: DayViewModel, busy: Boolean,
    onDone: () -> Unit,
) {
    var serving by remember(start) { mutableStateOf<FoodReference?>(null) }
    when {
        start == ChosenFoodStart.MANUAL -> {
            val draft = remember(day) { vm.newManualEntry(day) }
            FoodEditor(draft, onDismiss = onDone, onSave = { entry ->
                onDone()
                vm.addChosenFood(entry.copy(source = "manual", my_food_id = null)) {}
            }, creating = true, busy = busy)
        }
        serving == null -> SavedFoodPicker(foods, onDismiss = onDone, onPick = { serving = it })
        else -> SavedServingDialog(requireNotNull(serving), busy, onDismiss = { serving = null }) { quantity, unit ->
            vm.manualFood(requireNotNull(serving), day, quantity, unit)?.let { row ->
                onDone()
                vm.addChosenFood(row) {}
            }
        }
    }
}

@Composable
private fun SavedServingDialog(
    ref: FoodReference, busy: Boolean, onDismiss: () -> Unit, onAdd: (Double, String) -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    var amount by remember(ref.id) { mutableStateOf(ref.food.portion?.let(::displayAmount).orEmpty()) }
    var unit by remember(ref.id) { mutableStateOf(ref.food.unit.orEmpty()) }
    val quantity = amount.number()
    val issue = savedServingIssue(ref.food, quantity, unit)
    AlertDialog(onDismissRequest = onDismiss, title = {
        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
            FoodInitialTile(ref.food.name.orEmpty())
            Text(ref.food.label)
        }
    }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Text("Saved per ${ref.food.serving}")
            OutlinedTextField(amount, { amount = it }, colors = ahaarlyOutlinedFieldColors(), label = { Text("Amount eaten") },
                singleLine = true, isError = issue == SavedServingIssue.AMOUNT || issue == SavedServingIssue.NUTRITION)
            OutlinedTextField(unit, { unit = it }, colors = ahaarlyOutlinedFieldColors(), label = { Text("Unit") },
                singleLine = true, isError = issue == SavedServingIssue.UNIT || issue == SavedServingIssue.MEASURE)
            // LK-27: the first blocker sits beside the action, from the same check that gates it.
            issue?.let {
                Text(it.message, color = colors.warning, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }, confirmButton = {
        TextButton(enabled = issue == null && !busy, modifier = Modifier.semantics { issue?.let { stateDescription = it.message } },
            onClick = { if (issue == null) onAdd(requireNotNull(quantity), unit.trim()) }) { Text("Add to chat") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
internal fun SavedFoodPicker(foods: List<FoodReference>, onDismiss: () -> Unit, onPick: (FoodReference) -> Unit) {
    var query by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Choose a saved food") }, text = {
        Column {
            OutlinedTextField(query, { query = it }, colors = ahaarlyOutlinedFieldColors(), label = { Text("Search My Foods") }, singleLine = true)
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                val list = foods.filter { folded(it.food.label + " " + it.food.aliases.joinToString(" ")).contains(folded(query)) }
                if (foods.isEmpty()) Text("No saved foods yet. Save one in My Foods first.", Modifier.padding(top = AhaarlySpacing.s))
                else if (list.isEmpty()) Text("No matching saved foods.", Modifier.padding(top = AhaarlySpacing.s))
                list.forEach { menu -> SavedFoodPickerRow(menu.food.label) { onPick(menu) } }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

/** LK-22: one full-width target per saved food, including long wrapping names. */
@Composable
internal fun SavedFoodPickerRow(label: String, onPick: () -> Unit) {
    ActionSheetRow(title = label, horizontalInset = AhaarlySpacing.s, onClick = onPick)
}
