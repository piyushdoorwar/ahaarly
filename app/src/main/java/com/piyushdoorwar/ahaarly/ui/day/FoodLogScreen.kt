package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.health.NutritionRetrySelection
import com.piyushdoorwar.ahaarly.core.model.FoodReference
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
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine
import com.piyushdoorwar.ahaarly.ui.components.FoodInitialTile
import com.piyushdoorwar.ahaarly.ui.components.FoodSourceIcon
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.components.StatusBadge
import com.piyushdoorwar.ahaarly.ui.components.icon
import com.piyushdoorwar.ahaarly.ui.components.PinnedPageBar
import com.piyushdoorwar.ahaarly.ui.components.LocalHeaderIconColor
import com.piyushdoorwar.ahaarly.ui.components.pageBand
import com.piyushdoorwar.ahaarly.ui.components.TooltipIconButton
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
    val orphanRecovery by vm.orphanRecovery.collectAsStateWithLifecycle()
    val foods by vm.foods.collectAsStateWithLifecycle(emptyList())
    val action by vm.action.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val logged = rows.filter(FoodEntry::isLogged)
    val pending = rows.filter { it.status == "pending_delete" }
    var addOptions by rememberSaveable(day.toString()) { mutableStateOf(false) }
    var adding by remember(day) { mutableStateOf<FoodEntry?>(null) }
    var editing by remember(day) { mutableStateOf<FoodEntry?>(null) }
    var review by remember(day) { mutableStateOf<Pair<FoodEntry?, FoodEntry>?>(null) }
    val removal by vm.logRemoval.collectAsStateWithLifecycle()
    var chooseFood by remember(day) { mutableStateOf(false) }
    var serving by remember(day) { mutableStateOf<FoodReference?>(null) }
    val clock = remember { DateTimeFormatter.ofPattern("HH:mm") }

    LifecycleResumeEffect(day) {
        vm.showDay(day)
        onPauseOrDispose { vm.hideDay(day) }
    }
    val list = rememberLazyListState()
    val dayLabel = foodLogDayLabel(day, today)
    val addFood: @Composable () -> Unit = {
        TooltipIconButton(AppIcons.add, "Add food",
            tint = LocalHeaderIconColor.current ?: colors.ink, enabled = !action.busy) { addOptions = true }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        (action.error ?: action.status)?.let { status ->
            ActivityStatusLine(status, if (action.error == null) ActivityStatus.RUNNING else ActivityStatus.FAILED,
                modifier = Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = 16.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth(), state = list,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                pageBand("Food log", dayLabel, onBack, addFood)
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
                item { FoodLogTotals(logged) }
                if (logged.isEmpty()) item { Text("Nothing logged for this day.", color = colors.muted) }
                val meals = foodLogMeals(logged)
                meals.forEachIndexed { index, (meal, entries) ->
                    item(key = "meal:${meal.key}") {
                        Column {
                            if (index > 0) HorizontalDivider(Modifier.padding(top = 4.dp, bottom = 16.dp), color = colors.border)
                            Row(Modifier.fillMaxWidth().padding(end = 48.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(painterResource(meal.icon()), null, Modifier.size(20.dp), tint = colors.accent)
                                Text(meal.label, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                                Text("${displayAmount(entries.sumOf(FoodEntry::kcal), "kcal")} kcal", color = colors.muted,
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                            }
                        }
                    }
                    items(entries, key = { it.id }) { entry ->
                        val linked = linkedDrinks.firstOrNull { it.foodEntryId == entry.id && it.status != DRINK_DELETING }
                        val origin = origins.firstOrNull { it.id == entry.proposal_message_id }
                        LogEntryRow(entry, linked, clock, action.busy, logIssues[entry.id], onEdit = { editing = entry },
                            onRemove = { vm.requestLogRemoval(entry, linked) }, onSaveFood = { onSaveEntry(entry.id) },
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
                        val recovery = orphanRecovery?.takeIf { it.day == day &&
                            it.record.recordId == orphan.recordId && it.kind == OrphanRecoveryKind.RESTORE }
                        if (recovery?.busy == true) ActivityStatusLine("Adding back to my log…", ActivityStatus.RUNNING)
                        recovery?.error?.let { ActivityStatusLine(it, ActivityStatus.FAILED) }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (orphan.entry != null) TextButton(enabled = !action.busy, onClick = { vm.restoreOrphan(day, orphan) }) {
                                Text(if (recovery?.error != null && !recovery.stale) "Retry add back" else "Add back to my log")
                            }
                            TextButton(enabled = !action.busy, onClick = { vm.requestOrphanRemoval(day, orphan) }) { Text("Remove from Health Connect") }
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
            PinnedPageBar("Food log", list, onBack, subtitle = dayLabel, modifier = Modifier.align(Alignment.TopCenter), actions = addFood)
        }
    }
    if (addOptions) ActionSheet(onDismiss = { addOptions = false }, title = "Add food") {
        ActionSheetRow("Log manually", enabled = !action.busy, icon = AppIcons.edit) {
            addOptions = false
            adding = vm.newManualEntry(day)
        }
        ActionSheetRow("Log saved food", enabled = !action.busy, icon = AppIcons.savedFood) {
            addOptions = false
            chooseFood = true
        }
    }
    orphanRecovery?.takeIf { it.day == day && it.kind == OrphanRecoveryKind.REMOVE }?.let { attempt ->
        AlertDialog(onDismissRequest = { vm.dismissOrphanRemoval(day, attempt.record.recordId) },
            title = { Text("Remove from Health Connect?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${attempt.record.name} will be deleted from Health Connect. This can't be undone.")
                    if (attempt.busy) ActivityStatusLine("Removing from Health Connect…", ActivityStatus.RUNNING)
                    attempt.error?.let { ActivityStatusLine(it, ActivityStatus.FAILED) }
                }
            },
            confirmButton = { TextButton(enabled = !action.busy && attempt.canStart,
                onClick = { vm.confirmOrphanRemoval(day, attempt.record.recordId) }) {
                Text(if (attempt.busy) "Removing…" else if (attempt.error != null && !attempt.stale) "Retry" else "Remove",
                    color = if (attempt.canStart && !action.busy) colors.danger else colors.muted)
            } },
            dismissButton = { TextButton(enabled = !attempt.busy,
                onClick = { vm.dismissOrphanRemoval(day, attempt.record.recordId) }) { Text("Cancel") } })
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
                // LK-19: keep reviewed values until the local transaction commits; sync follows.
                if (original == null) vm.approveManual(edited, onLocalSaved = { review = null })
                else vm.approveLogEdit(original, edited, linked) { review = null }
            }, enabled = !action.busy, previous = original, drinks = listOfNotNull(revised), hydrationSync = hydrationSync,
            saving = action.savingLocally, saveError = action.error)
    }
    removal?.takeIf { it.entry.date == day.toString() }?.let { attempt ->
        DeleteLogDialog(attempt.entry, { vm.dismissLogRemoval(attempt.entry.id) }, attempt.linked,
            removal = attempt, enabled = !action.busy) { vm.confirmLogRemoval(attempt.entry.id) }
    }
}

internal fun foodLogDayLabel(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> day.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))
}

internal fun otherAffectedDays(dates: List<String>, current: LocalDate): List<LocalDate> =
    NutritionRetrySelection.affectedDays(dates).filter { it != current }

@Composable
private fun FoodLogTotals(entries: List<FoodEntry>) {
    val colors = LocalAhaarlyColors.current
    val summary = remember(entries) { dayNutritionSummary(entries) }
    val macros = listOf("Protein", "Carbs", "Fat").zip(summary.grams)
    Surface(Modifier.fillMaxWidth(), color = colors.surface, shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, colors.border)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(displayAmount(summary.kcal, "kcal"), Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), color = colors.ink)
                Text("kcal", Modifier.alignByBaseline(), style = MaterialTheme.typography.labelMedium, color = colors.muted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                macros.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.muted)
                        Text("${displayAmount(value, "g")} g", color = colors.ink,
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
    }
}

@Composable
private fun LogGroupHeading(title: String, detail: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (detail != null) Text(detail, color = LocalAhaarlyColors.current.muted)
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
        add("${displayAmount(entry.quantity, entry.unit)} ${entry.unit}")
        add(time.format(clock))
        if (drink != null) add("${displayAmount(drink.volumeMl, "mL")} mL fluid")
    }.joinToString(" · ")
    val macros = "P ${displayAmount(entry.protein_g, "g")} g  C ${displayAmount(entry.carbs_g, "g")} g  F ${displayAmount(entry.fat_g, "g")} g"
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).heightIn(min = 48.dp).combinedClickable(enabled = !busy,
                onClickLabel = "Edit", onClick = onEdit, onLongClickLabel = "Show entry options",
                onLongClick = { menuOpen = true }).padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(entry.foodItem().recordName, Modifier.weight(1f).alignByBaseline(), maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = colors.ink, style = MaterialTheme.typography.bodyLarge)
                    Text("${displayAmount(entry.kcal, "kcal")} kcal", Modifier.alignByBaseline(), color = colors.ink,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        FoodSourceIcon(entry)
                        Text(description, color = colors.muted,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                    }
                    when (entry.status) {
                        "confirmed" -> ActivityStatusLine("Saving to Health Connect", ActivityStatus.RUNNING)
                        "sync_failed" -> StatusBadge("Not in Health Connect", colors.danger)
                    }
                }
                Text(macros, color = colors.muted, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                entry.sync_error?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
            }
            Box {
                HeaderIcon(AppIcons.more, "Options for ${entry.name}", Modifier, enabled = !busy, onClick = { menuOpen = true })
                DropdownMenu(expanded = menuOpen && !busy, onDismissRequest = { menuOpen = false }) {
                    fun select(action: () -> Unit): () -> Unit = { menuOpen = false; action() }
                    DropdownMenuItem(text = { Text("Edit") }, onClick = select(onEdit))
                    if (entry.source != "my_food") DropdownMenuItem(text = { Text("Save to My Foods") },
                        leadingIcon = { Icon(painterResource(AppIcons.savedFood), null) }, onClick = select(onSaveFood))
                    if (onOpenChat != null) DropdownMenuItem(text = { Text("Open in chat") }, onClick = select(onOpenChat))
                    DropdownMenuItem(text = { Text("Remove", color = colors.danger) }, onClick = select(onRemove))
                }
            }
        }
        if (entry.status == "sync_failed" || entry.sync_error == "Health Connect permission not granted") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (entry.status == "sync_failed") TextButton(enabled = !busy, onClick = onRetry) { Text("Retry sync") }
                if (entry.sync_error == "Health Connect permission not granted") {
                    TextButton(enabled = !busy, onClick = onAllow) { Text("Allow Health Connect") }
                }
            }
        }
        if (issue != null) {
            Text(issue, color = colors.warning)
            TextButton(enabled = !busy, onClick = onReview) { Text("Review and re-save") }
        }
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
