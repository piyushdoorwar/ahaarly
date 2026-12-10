package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.data.db.DRINK_DELETING
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.withFoodEdit
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.LogOrigin
import com.piyushdoorwar.ahaarly.data.db.foodItem
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.data.db.summary
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine
import com.piyushdoorwar.ahaarly.ui.components.FoodInitialTile
import com.piyushdoorwar.ahaarly.ui.components.FoodSourceIcon
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.components.icon
import com.piyushdoorwar.ahaarly.ui.foods.SectionHeader
import com.piyushdoorwar.ahaarly.ui.foods.number
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun FoodLogScreen(
    vm: DayViewModel, requestNutritionPermission: () -> Unit, day: LocalDate, hydrationSync: Boolean,
    onOpenAffectedDay: (LocalDate) -> Unit,
    onSaveEntry: (String) -> Unit,
    onOpenChat: (LogOrigin) -> Unit, onBack: () -> Unit,
) {
    val today by vm.today.collectAsStateWithLifecycle()
    val rows by remember(day) { vm.log(day) }.collectAsStateWithLifecycle(emptyList())
    val linkedDrinks by remember(day) { vm.linkedDrinks(day) }.collectAsStateWithLifecycle(emptyList())
    val origins by remember(day) { vm.logOrigins(day) }.collectAsStateWithLifecycle(emptyList())
    val others by vm.otherNutrition.collectAsStateWithLifecycle()
    val logIssues by vm.logIssues.collectAsStateWithLifecycle()
    val orphans by vm.orphans.collectAsStateWithLifecycle()
    val unsynced by vm.unsynced.collectAsStateWithLifecycle()
    var removingOrphan by remember(day) { mutableStateOf<OrphanRecord?>(null) }
    val foods by vm.foods.collectAsStateWithLifecycle(emptyList())
    val action by vm.action.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val logged = rows.filter(FoodEntry::isLogged)
    val pending = rows.filter { it.status == "pending_delete" }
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
        SectionHeader("Food log", onBack, subtitle = foodLogDayLabel(day, today))
        (action.error ?: action.status)?.let { status ->
            ActivityStatusLine(status, if (action.error == null) ActivityStatus.RUNNING else ActivityStatus.FAILED,
                modifier = Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = 16.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium)
        }
        LazyColumn(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // HC-20: entries on any day that are not in Health Connect, with one retry for all of them.
            if (unsynced.isNotEmpty()) item {
                val days = otherAffectedDays(unsynced.map(FoodEntry::date), day)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${unsynced.size} ${if (unsynced.size == 1) "entry is" else "entries are"} not in Health Connect",
                        color = colors.warning, style = MaterialTheme.typography.titleSmall)
                    if (days.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState())) {
                        days.forEach { affected ->
                            TextButton(enabled = !action.busy, onClick = { onOpenAffectedDay(affected) }) {
                                Text(affected.format(DateTimeFormatter.ofPattern("EEE, d MMM")))
                            }
                        }
                    }
                    TextButton(enabled = !action.busy, onClick = vm::retryAll) { Text("Retry all") }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayTotals(logged)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        PrimaryButton({ adding = vm.newManualEntry(day) }, enabled = !action.busy) { Text("Log manually") }
                        TextButton(onClick = { chooseFood = true }, enabled = !action.busy) { Text("Log saved food") }
                    }
                }
            }
            if (logged.isEmpty()) item { Text("No foods logged for this day.", color = colors.muted) }
            MealType.entries.forEach { meal ->
                val entries = logged.filter { it.meal_type == meal.key }
                if (entries.isNotEmpty()) item {
                    LogGroupHeading(meal.label, "${displayAmount(entries.sumOf(FoodEntry::kcal), "kcal")} kcal", meal = meal)
                }
                items(entries, key = { it.id }) { entry ->
                    val linked = linkedDrinks.firstOrNull { it.foodEntryId == entry.id && it.status != DRINK_DELETING }
                    val origin = origins.firstOrNull { it.id == entry.proposal_message_id }
                    LogEntryRow(entry, linked, clock, action.busy, logIssues[entry.id], onEdit = { editing = entry },
                        onRemove = { deleting = entry }, onSaveFood = { onSaveEntry(entry.id) },
                        onOpenChat = origin?.let { { onOpenChat(it) } }, onRetry = { vm.retryLogEntry(entry.id) },
                        onAllow = requestNutritionPermission, onReview = { review = entry to entry })
                }
            }
            if (pending.isNotEmpty()) item { LogGroupHeading("Removal pending") }
            items(pending, key = { it.id }) { entry ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.summary(), color = colors.warning)
                    entry.sync_error?.let { Text(it, color = colors.muted) }
                    if (entry.sync_error == "Health Connect permission not granted") {
                        TextButton(enabled = !action.busy, onClick = requestNutritionPermission) { Text("Allow Health Connect") }
                    }
                    TextButton(enabled = !action.busy, onClick = { vm.removeLogged(entry) }) { Text("Retry removal") }
                }
            }
            // HC-19: Ahaarly records in Health Connect with no entry in this log.
            if (orphans.isNotEmpty()) item {
                LogGroupHeading("In Health Connect only", "Ahaarly wrote these, but they are not in this food log.")
            }
            items(orphans, key = { "orphan:${it.recordId}" }) { orphan ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${orphan.name} · ${orphan.time.format(clock)}" +
                        (orphan.kcal?.let { " · ${displayAmount(it, "kcal")} kcal" } ?: ""))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (orphan.entry != null) TextButton(enabled = !action.busy, onClick = { vm.restoreOrphan(orphan) }) {
                            Text("Add back to my log")
                        }
                        TextButton(enabled = !action.busy, onClick = { removingOrphan = orphan }) { Text("Remove from Health Connect") }
                    }
                }
            }
            if (others.isNotEmpty()) item {
                LogGroupHeading("Also in Health Connect", "${displayAmount(others.sumOf { it.kcal ?: 0.0 }, "kcal")} kcal from other apps")
            }
            items(others, key = { "other:${it.id}" }) { other ->
                Text("${other.name} · ${other.source} · ${other.time.format(clock)}" +
                    (other.kcal?.let { " · ${displayAmount(it, "kcal")} kcal" } ?: ""))
            }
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
        AlertDialog(onDismissRequest = { serving = null }, title = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FoodInitialTile(ref.food.name.orEmpty())
                Text(ref.food.label)
            }
        },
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
}

internal fun foodLogDayLabel(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> day.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))
}

internal fun otherAffectedDays(dates: List<String>, current: LocalDate): List<LocalDate> =
    dates.asSequence().distinct().map(LocalDate::parse).filter { it != current }.toList()

@Composable
private fun LogGroupHeading(title: String, detail: String? = null, meal: MealType? = null) {
    val colors = LocalAhaarlyColors.current
    val label: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (meal != null) Icon(painterResource(meal.icon()), null, Modifier.size(20.dp), tint = colors.muted)
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        }
    }
    if (meal != null && detail != null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            label()
            Text(detail, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            label()
            if (detail != null) Text(detail, color = colors.muted)
        }
    }
}

@Composable
private fun LogEntryRow(
    entry: FoodEntry, drink: DrinkEntry?, clock: DateTimeFormatter, busy: Boolean, issue: String?,
    onEdit: () -> Unit, onRemove: () -> Unit, onSaveFood: () -> Unit, onOpenChat: (() -> Unit)?,
    onRetry: () -> Unit, onAllow: () -> Unit, onReview: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    var menuOpen by remember { mutableStateOf(false) }
    val time = Instant.ofEpochMilli(entry.eaten_at).atOffset(ZoneOffset.ofTotalSeconds(entry.eaten_at_offset))
    val description = buildList {
        add(time.format(clock))
        add("${displayAmount(entry.kcal, "kcal")} kcal")
        add("P ${displayAmount(entry.protein_g, "g")} g")
        add("C ${displayAmount(entry.carbs_g, "g")} g")
        add("F ${displayAmount(entry.fat_g, "g")} g")
        if (drink != null) add("${displayAmount(drink.volumeMl, "mL")} mL")
    }.joinToString(" · ")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).heightIn(min = 48.dp).combinedClickable(enabled = !busy,
                onClickLabel = "Edit", onClick = onEdit, onLongClickLabel = "Show entry options",
                onLongClick = { menuOpen = true }).padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    FoodSourceIcon(entry)
                    Text("${entry.foodItem().recordName} · ${displayAmount(entry.quantity, entry.unit)} ${entry.unit}",
                        style = MaterialTheme.typography.titleSmall)
                }
                Text(description, color = colors.muted, style = MaterialTheme.typography.bodySmall)
                when (entry.status) {
                    "confirmed" -> ActivityStatusLine("Saving to Health Connect", ActivityStatus.RUNNING)
                    "sync_failed" -> {
                        ActivityStatusLine("Not in Health Connect", ActivityStatus.FAILED)
                        entry.sync_error?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            Box {
                HeaderIcon(AppIcons.more, "Options for ${entry.name}", Modifier, enabled = !busy, onClick = { menuOpen = true })
                DropdownMenu(expanded = menuOpen && !busy, onDismissRequest = { menuOpen = false }) {
                    fun select(action: () -> Unit): () -> Unit = { menuOpen = false; action() }
                    DropdownMenuItem(text = { Text("Edit") }, onClick = select(onEdit))
                    DropdownMenuItem(text = { Text("Remove") }, onClick = select(onRemove))
                    if (entry.source != "my_food") DropdownMenuItem(text = { Text("Save to My Foods") },
                        leadingIcon = { Icon(painterResource(AppIcons.savedFood), null) }, onClick = select(onSaveFood))
                    if (onOpenChat != null) DropdownMenuItem(text = { Text("Open in chat") }, onClick = select(onOpenChat))
                    if (entry.status == "sync_failed") DropdownMenuItem(text = { Text("Retry sync") }, onClick = select(onRetry))
                    if (entry.sync_error == "Health Connect permission not granted") {
                        DropdownMenuItem(text = { Text("Allow Health Connect") }, onClick = select(onAllow))
                    }
                }
            }
        }
        if (issue != null) {
            Text(issue, color = colors.warning)
            TextButton(enabled = !busy, onClick = onReview) { Text("Review and re-save") }
        }
        HorizontalDivider(color = colors.border)
    }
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
