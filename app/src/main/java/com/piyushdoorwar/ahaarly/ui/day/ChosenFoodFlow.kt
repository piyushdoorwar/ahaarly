package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.ui.components.LimitedTextField
import com.piyushdoorwar.ahaarly.core.text.TextLimit
import com.piyushdoorwar.ahaarly.ui.components.FormSheet
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.ui.components.DialogHeader
import com.piyushdoorwar.ahaarly.ui.components.pressFeel
import com.piyushdoorwar.ahaarly.ui.components.staggerIn
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.ui.components.FoodInitialTile
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.foods.number
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalDate

/**
 * MP-70/MP-73: Select food (picker, then amount). Finishing it adds a local chat turn whose
 * proposal card is the review; nothing reaches Health Connect here.
 */
@Composable
internal fun ChosenFoodFlow(
    day: LocalDate, foods: List<FoodReference>, vm: DayViewModel, busy: Boolean, onDone: () -> Unit,
) {
    var serving by remember { mutableStateOf<FoodReference?>(null) }
    val lastLogged by vm.lastLoggedFoods.collectAsStateWithLifecycle(emptyList())
    if (serving == null) SavedFoodPicker(foods, lastLogged, onDismiss = onDone, onPick = { serving = it })
    else SavedServingDialog(requireNotNull(serving), busy, onDismiss = { serving = null }) { quantity, unit ->
        vm.manualFood(requireNotNull(serving), day, quantity, unit)?.let { row ->
            onDone()
            vm.addChosenFood(row) {}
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
    FormSheet(onDismissRequest = onDismiss, title = {
        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
            FoodInitialTile(ref.food.name.orEmpty())
            Text(ref.food.label)
        }
    }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Text("Saved per ${ref.food.serving}")
            com.piyushdoorwar.ahaarly.ui.components.NumberField(amount, { amount = it }, "Amount eaten", Modifier.fillMaxWidth(),
                isError = issue == SavedServingIssue.AMOUNT || issue == SavedServingIssue.NUTRITION)
            LimitedTextField(unit, { unit = it }, limit = TextLimit.UNIT, label = { Text("Unit") },
                singleLine = true, isError = issue == SavedServingIssue.UNIT || issue == SavedServingIssue.MEASURE)
            // LK-27: the first blocker sits beside the action, from the same check that gates it.
            com.piyushdoorwar.ahaarly.ui.components.ReasonLine(issue?.message, color = colors.warning)
        }
    }, confirmButton = {
        PrimaryButton(enabled = issue == null && !busy, modifier = Modifier.semantics { issue?.let { stateDescription = it.message } },
            onClick = { if (issue == null) onAdd(requireNotNull(quantity), unit.trim()) }) { Text("Add to chat") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

/**
 * LK-72: "Choose a saved food" is a bottom sheet that opens at half height and drags to full
 * height, with search pinned at the top. Each 56dp row shows the lettered tile, name, serving and
 * kcal. On first open the visible rows fade in 20ms apart (at most eight). Choosing a food
 * highlights its row, the sheet leaves, and the proposal card grows in (LK-68). Search, selection
 * and focus rules are unchanged.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SavedFoodPicker(foods: List<FoodReference>, lastLogged: List<String> = emptyList(), onDismiss: () -> Unit, onPick: (FoodReference) -> Unit) {
    val colors = LocalAhaarlyColors.current
    var query by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<String?>(null) }
    // NV-17: half of a short window shows no foods, so there the sheet opens at full height.
    val short = com.piyushdoorwar.ahaarly.ui.components.LocalWindowShape.current.short
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = remember { short })
    LaunchedEffect(short) { if (short && sheet.isVisible) sheet.expand() }
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = colors.surface, contentColor = colors.ink) {
        // LK-72: the keyboard would cover the half-height sheet, so it takes the full height and ends above it.
        val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        LaunchedEffect(typing) { if (typing) sheet.expand() }
        Column(Modifier.fillMaxWidth().then(if (typing) Modifier.fillMaxHeight() else Modifier).navigationBarsPadding().imePadding()) {
            Column(Modifier.padding(horizontal = AhaarlySpacing.l), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                DialogHeader("Choose a saved food", onDismiss)
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), colors = ahaarlyOutlinedFieldColors(),
                    label = { Text("Search My Foods") }, singleLine = true)
            }
            val shelf = remember(foods, lastLogged, query) { com.piyushdoorwar.ahaarly.core.model.FoodShelf.arrange(foods, lastLogged, query) } // MF-21
            val list = shelf.all
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = AhaarlySpacing.s)) {
                if (foods.isEmpty()) item { Text("No saved foods yet. Save one in My Foods first.", Modifier.padding(AhaarlySpacing.l)) }
                else if (list.isEmpty()) item { Text("No matching saved foods.", Modifier.padding(AhaarlySpacing.l)) }
                fun rows(refs: List<FoodReference>, group: String, first: Int) = itemsIndexed(refs, key = { _, ref -> group + ref.id }) { place, menu ->
                    val index = first + place
                    SavedFoodPickerRow(menu.food.label, food = menu.food, highlighted = chosen == group + menu.id,
                        modifier = Modifier.staggerIn(query.isEmpty(), index, AhaarlyMotion.PICKER_STAGGER, 8)) {
                        if (chosen != null) return@SavedFoodPickerRow
                        chosen = group + menu.id
                        scope.launch {
                            sheet.hide()
                            onPick(menu)
                        }
                    }
                }
                val title = Modifier.padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s)
                if (shelf.recent.isNotEmpty()) {
                    item(key = "recent") { com.piyushdoorwar.ahaarly.ui.foods.ListGroupTitle("Recent", title) }
                    rows(shelf.recent, "recent:", 0)
                    item(key = "all") { com.piyushdoorwar.ahaarly.ui.foods.ListGroupTitle("All foods", title) }
                }
                rows(list, "", shelf.recent.size)
            }
        }
    }
}

/** LK-22, LK-72: one full-width 56dp target per saved food, including long wrapping names. */
@Composable
internal fun SavedFoodPickerRow(
    label: String, modifier: Modifier = Modifier, food: MyFood? = null, highlighted: Boolean = false, onPick: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).pressFeel(interaction)
            .background(if (highlighted) colors.primaryTint else colors.surface)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, role = Role.Button, onClick = onPick)
            .padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.s),
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), verticalAlignment = Alignment.CenterVertically,
    ) {
        FoodInitialTile(food?.name ?: label)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
            food?.serving?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
        }
        food?.nutrients?.get("kcal")?.let {
            Text("${displayAmount(it, "kcal")} kcal", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = colors.ink)
        }
    }
}
