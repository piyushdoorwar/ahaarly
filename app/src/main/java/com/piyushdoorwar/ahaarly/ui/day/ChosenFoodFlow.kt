package com.piyushdoorwar.ahaarly.ui.day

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
import com.piyushdoorwar.ahaarly.core.model.SavedServingIssue
import com.piyushdoorwar.ahaarly.ui.components.ReasonLine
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.ui.components.FoodInitialTile
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.ZonedDateTime

/**
 * CF-20: Select food is the picker alone. Choosing a food adds a local chat turn whose proposal card is the
 * review and has its own Save; nothing reaches Health Connect here.
 */
@Composable
internal fun ChosenFoodFlow(foods: List<FoodReference>, vm: DayViewModel, onDone: () -> Unit) {
    val opened = remember { ZonedDateTime.now() } // NC-19: picked after midnight, it still files on the day shown here.
    val lastLogged by vm.lastLoggedFoods.collectAsStateWithLifecycle(emptyList())
    SavedFoodPicker(foods, lastLogged, onDismiss = onDone, onPick = { ref, chosenAt ->
        onDone()
        vm.chooseFood(ref, chosenAt, opened)
    })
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
internal fun SavedFoodPicker(foods: List<FoodReference>, lastLogged: List<String> = emptyList(), onDismiss: () -> Unit, onPick: (FoodReference, ZonedDateTime) -> Unit) {
    val colors = LocalAhaarlyColors.current
    var query by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<String?>(null) }
    // CF-25: the row whose food cannot be logged yet; the picker stays open.
    var incomplete by remember { mutableStateOf<String?>(null) }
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
                        problem = SavedServingIssue.DETAILS.message.takeIf { incomplete == group + menu.id && menu.food.issues().isNotEmpty() },
                        modifier = Modifier.staggerIn(query.isEmpty(), index, AhaarlyMotion.PICKER_STAGGER, 8)) {
                        if (chosen != null) return@SavedFoodPickerRow
                        if (menu.food.issues().isNotEmpty()) {
                            incomplete = group + menu.id
                            return@SavedFoodPickerRow
                        }
                        chosen = group + menu.id
                        val chosenAt = ZonedDateTime.now() // CF-26: the moment of the tap, not of the closed sheet.
                        scope.launch {
                            sheet.hide()
                            onPick(menu, chosenAt)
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
    label: String, modifier: Modifier = Modifier, food: MyFood? = null, highlighted: Boolean = false,
    problem: String? = null, onPick: () -> Unit,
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
            ReasonLine(problem, color = colors.warning)
        }
        food?.nutrients?.get("kcal")?.let {
            Text("${displayAmount(it, "kcal")} kcal", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = colors.ink)
        }
    }
}
