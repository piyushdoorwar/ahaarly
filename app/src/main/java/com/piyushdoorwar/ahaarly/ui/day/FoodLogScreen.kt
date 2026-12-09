package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.data.db.DRINK_DELETING
import com.piyushdoorwar.ahaarly.data.db.withFoodEdit
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.data.db.summary
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.foods.MyFoodEditor
import com.piyushdoorwar.ahaarly.ui.foods.SectionHeader
import com.piyushdoorwar.ahaarly.ui.foods.number
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@Composable
fun FoodLogScreen(vm: DayViewModel, requestNutritionPermission: () -> Unit, initialDate: String? = null, hydrationSync: Boolean = false, onBack: () -> Unit) {
    val today by vm.today.collectAsStateWithLifecycle()
    var date by rememberSaveable { mutableStateOf(initialDate ?: today.toString()) }
    val day = LocalDate.parse(date)
    val rows by remember(day) { vm.log(day) }.collectAsStateWithLifecycle(emptyList())
    val linkedDrinks by remember(day) { vm.linkedDrinks(day) }.collectAsStateWithLifecycle(emptyList())
    val others by vm.otherNutrition.collectAsStateWithLifecycle()
    val logIssues by vm.logIssues.collectAsStateWithLifecycle()
    val orphans by vm.orphans.collectAsStateWithLifecycle()
    val unsynced by vm.unsynced.collectAsStateWithLifecycle()
    var removingOrphan by remember(day) { mutableStateOf<OrphanRecord?>(null) }
    val foods by vm.foods.collectAsStateWithLifecycle(emptyList())
    val action by vm.action.collectAsStateWithLifecycle()
    val foodDraft by vm.foodDraft.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val logged = rows.filter(FoodEntry::isLogged)
    var adding by remember(day) { mutableStateOf<FoodEntry?>(null) }
    var editing by remember(day) { mutableStateOf<FoodEntry?>(null) }
    var review by remember(day) { mutableStateOf<Pair<FoodEntry?, FoodEntry>?>(null) }
    var deleting by remember(day) { mutableStateOf<FoodEntry?>(null) }
    var chooseFood by remember(day) { mutableStateOf(false) }
    var serving by remember(day) { mutableStateOf<FoodReference?>(null) }
    val clock = remember { DateTimeFormatter.ofPattern("HH:mm") }

    LifecycleResumeEffect(day) {
        vm.showDay(day)
        onPauseOrDispose { vm.hideDay(day) }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionHeader("Food log", onBack)
        FoodDatePicker(day, today, !action.busy) { date = it.toString() }
        LazyColumn(Modifier.fillMaxWidth().widthIn(max = ScreenContentWidth), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // HC-20: entries on any day that are not in Health Connect, with one retry for all of them.
            if (unsynced.isNotEmpty()) item {
                val days = unsynced.map { LocalDate.parse(it.date) }.distinct()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${unsynced.size} ${if (unsynced.size == 1) "entry is" else "entries are"} not in Health Connect",
                        color = colors.warning, style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        days.forEach { affected ->
                            TextButton(enabled = !action.busy && affected != day, onClick = { date = affected.toString() }) {
                                Text(affected.format(DateTimeFormatter.ofPattern("EEE, d MMM")))
                            }
                        }
                    }
                    TextButton(enabled = !action.busy, onClick = vm::retryAll) { Text("Retry all") }
                }
            }
            item {
                DayTotals(logged)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton({ adding = vm.newManualEntry(day) }, enabled = !action.busy) { Text("Log manually") }
                    TextButton(onClick = { chooseFood = true }, enabled = !action.busy) { Text("Log saved food") }
                }
            }
            if (logged.isEmpty()) item { Text("No foods logged for this day.", color = colors.muted) }
            MealType.entries.forEach { meal ->
                val entries = logged.filter { it.meal_type == meal.key }
                if (entries.isNotEmpty()) item { Text(meal.label, style = MaterialTheme.typography.titleMedium) }
                items(entries, key = { it.id }) { entry ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(entry.summary(), style = MaterialTheme.typography.titleSmall)
                        val time = Instant.ofEpochMilli(entry.eaten_at).atOffset(ZoneOffset.ofTotalSeconds(entry.eaten_at_offset))
                        Text(time.format(clock), color = colors.muted)
                        entry.sync_error?.let { Text(it, color = colors.warning) }
                        if (entry.sync_error == "Health Connect permission not granted") {
                            TextButton(enabled = !action.busy, onClick = requestNutritionPermission) { Text("Allow Health Connect") }
                        }
                        logIssues[entry.id]?.let {
                            Text(it, color = colors.warning)
                            TextButton(enabled = !action.busy, onClick = { review = entry to entry }) { Text("Review and re-save") }
                        }
                        Row {
                            TextButton(enabled = !action.busy, onClick = { editing = entry }) { Text("Edit") }
                            TextButton(enabled = !action.busy, onClick = { deleting = entry }) { Text("Remove") }
                            if (entry.source != "my_food") TextButton(enabled = !action.busy, onClick = { vm.draftFood(entry.id) }) {
                                Text("Save to My Foods")
                            }
                            if (entry.status != "synced") TextButton(enabled = !action.busy, onClick = { vm.retrySync(listOf(entry)) }) { Text("Retry sync") }
                        }
                        HorizontalDivider(color = colors.border)
                    }
                }
            }
            items(rows.filter { it.status == "pending_delete" }, key = { it.id }) { pending ->
                Text("${pending.summary()} · Removal pending", color = colors.warning)
                pending.sync_error?.let { Text(it, color = colors.muted) }
                if (pending.sync_error == "Health Connect permission not granted") {
                    TextButton(enabled = !action.busy, onClick = requestNutritionPermission) { Text("Allow Health Connect") }
                }
                TextButton(enabled = !action.busy, onClick = { vm.removeLogged(pending) }) { Text("Retry removal") }
            }
            // HC-19: Ahaarly records in Health Connect with no entry in this log.
            if (orphans.isNotEmpty()) item {
                Text("In Health Connect only", style = MaterialTheme.typography.titleMedium)
                Text("Ahaarly wrote these, but they are not in this food log.", color = colors.muted)
            }
            items(orphans, key = { "orphan:${it.recordId}" }) { orphan ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${orphan.name} · ${orphan.time.format(clock)}" +
                        (orphan.kcal?.let { " · ${displayAmount(it, "kcal")} kcal" } ?: ""))
                    Row {
                        if (orphan.entry != null) TextButton(enabled = !action.busy, onClick = { vm.restoreOrphan(orphan) }) {
                            Text("Add back to my log")
                        }
                        TextButton(enabled = !action.busy, onClick = { removingOrphan = orphan }) { Text("Remove from Health Connect") }
                    }
                }
            }
            if (others.isNotEmpty()) item {
                Text("Also in Health Connect", style = MaterialTheme.typography.titleMedium)
                Text("${displayAmount(others.sumOf { it.kcal ?: 0.0 }, "kcal")} kcal from other apps", color = colors.muted)
            }
            items(others, key = { "other:${it.id}" }) { other ->
                Text("${other.name} · ${other.source} · ${other.time.format(clock)}" +
                    (other.kcal?.let { " · ${displayAmount(it, "kcal")} kcal" } ?: ""))
            }
            action.status?.let { status -> item { Text(status, color = colors.muted) } }
            action.error?.let { error -> item { Text(error, color = colors.warning) } }
        }
    }
    removingOrphan?.let { orphan ->
        AlertDialog(onDismissRequest = { removingOrphan = null },
            title = { Text("Remove from Health Connect?") },
            text = { Text("${orphan.name} will be deleted from Health Connect. This can't be undone.") },
            confirmButton = { TextButton(onClick = { removingOrphan = null; vm.removeOrphan(orphan) }) { Text("Remove", color = colors.danger) } },
            dismissButton = { TextButton(onClick = { removingOrphan = null }) { Text("Cancel") } })
    }
    if (chooseFood) SavedFoodPicker(foods, onDismiss = { chooseFood = false }, onPick = { chooseFood = false; serving = it })
    serving?.let { ref ->
        var amount by remember(ref.id) { mutableStateOf(ref.food.portion?.let(::displayAmount).orEmpty()) }
        var unit by remember(ref.id) { mutableStateOf(ref.food.unit.orEmpty()) }
        val quantity = amount.number()
        val valid = quantity != null && ref.food.scale(quantity, unit) != null
        AlertDialog(onDismissRequest = { serving = null }, title = { Text(ref.food.label) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saved per ${ref.food.serving}")
                OutlinedTextField(amount, { amount = it }, label = { Text("Amount eaten") }, singleLine = true)
                OutlinedTextField(unit, { unit = it }, label = { Text("Unit") }, singleLine = true)
                if (!valid) Text("Use the saved unit or its known weight or volume.", color = colors.warning)
            } }, confirmButton = { TextButton(enabled = valid, onClick = {
                val row = vm.manualFood(ref, day, requireNotNull(quantity), unit.trim())
                if (row != null) review = null to row
                serving = null
            }) { Text("Review") } }, dismissButton = { TextButton(onClick = { serving = null }) { Text("Cancel") } })
    }
    adding?.let { draft ->
        FoodEditor(draft, onDismiss = { adding = null }, onSave = { entry ->
            adding = null
            review = null to entry
        }, creating = true)
    }
    editing?.let { original ->
        FoodEditor(original, onDismiss = { editing = null }, onSave = { edited ->
            editing = null
            review = (if (review == null) original else review?.first) to edited
        })
    }
    review?.takeIf { editing == null }?.let { (original, edited) ->
        val linked = linkedDrinks.firstOrNull { it.foodEntryId == original?.id && it.status != DRINK_DELETING }
        val revised = linked?.withFoodEdit(requireNotNull(original), edited)?.takeUnless { it == linked }
        ReviewSheet(listOf(edited), onDismiss = { review = null }, onEdit = { editing = it },
            onApprove = {
                review = null
                if (original == null) vm.approveManual(edited) else vm.approveLogEdit(original, edited, linked)
            }, enabled = !action.busy, previous = original, drinks = listOfNotNull(revised), hydrationSync = hydrationSync)
    }
    deleting?.let { entry ->
        val linked = linkedDrinks.firstOrNull { it.foodEntryId == entry.id && it.status != DRINK_DELETING }
        DeleteLogDialog(entry, { deleting = null }, linked) { deleting = null; vm.removeLogged(entry, linked = linked) }
    }
    foodDraft?.let { initial -> MyFoodEditor(initial, onDismiss = vm::clearFoodDraft, onSave = { vm.clearFoodDraft(); vm.saveFood(it) }) }
}

@Composable
private fun SavedFoodPicker(foods: List<FoodReference>, onDismiss: () -> Unit, onPick: (FoodReference) -> Unit) {
    var query by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Choose a saved food") }, text = {
        Column {
            OutlinedTextField(query, { query = it }, label = { Text("Search My Foods") }, singleLine = true)
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                val list = foods.filter { folded(it.food.label + " " + it.food.aliases.joinToString(" ")).contains(folded(query)) }
                if (list.isEmpty()) Text("No matching saved foods.", Modifier.padding(top = 8.dp))
                list.forEach { menu -> TextButton(onClick = { onPick(menu) }) { Text(menu.food.label) } }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
