package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import com.piyushdoorwar.ahaarly.ui.components.FoodLabelInsights
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.health.NutritionRetrySelection
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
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
import com.piyushdoorwar.ahaarly.ui.components.FoodTabSwitch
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
    onOpenChat: (LogOrigin) -> Unit, onBack: (() -> Unit)?, onMyFoods: () -> Unit,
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
    val retryFeedback by vm.logRetry.collectAsStateWithLifecycle()
    val retry = retryFeedback?.takeIf { it.day == day }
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
    val bandAdd = remember(day) { FocusRequester() }
    val pinnedAdd = remember(day) { FocusRequester() }
    val modalFocus = rememberModalFocusOwner()
    modalFocus.RestoreWhenClosed(addOptions || adding != null || chooseFood || serving != null ||
        review != null || editing != null || action.busy)
    val addFood: @Composable () -> Unit = {
        val band = LocalHeaderIconColor.current != null
        val opener = if (band) bandAdd else pinnedAdd
        TooltipIconButton(AppIcons.add, "Add food",
            tint = LocalHeaderIconColor.current ?: colors.ink, enabled = !action.busy,
            modifier = Modifier.focusRequester(opener)) {
            modalFocus.capture(opener, if (band) pinnedAdd else bandAdd)
            addOptions = true
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        (retry?.message ?: action.error ?: action.status ?: if (action.busy) "Wait for the current action to finish." else null)?.let { status ->
            val state = when {
                retry?.failed == true || action.error != null -> ActivityStatus.FAILED
                retry?.pending == false -> if (retry.targets.isEmpty()) ActivityStatus.WAITING else ActivityStatus.DONE
                else -> ActivityStatus.RUNNING
            }
            ActivityStatusLine(status, state,
                modifier = Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().padding(horizontal = AhaarlySpacing.l)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth(), state = list,
                contentPadding = PaddingValues(start = AhaarlySpacing.l, end = AhaarlySpacing.l, bottom = AhaarlySpacing.xl),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                // NV-05: the header names the day; the switch to My Foods sits at the top.
                pageBand(dayLabel, "Meals and totals for the day", onBack, addFood)
                item(key = "food-switch") { FoodTabSwitch(myFoods = false, onFoodLog = {}, onMyFoods = onMyFoods) }
                // HC-20: entries on any day that are not in Health Connect, with one retry for all of them.
                if (unsynced.isNotEmpty() || retry?.pending == true && retry.all) item(key = "sync-banner") {
                    val days = otherAffectedDays(unsynced.map(FoodEntry::date), day)
                    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                        Text("${unsynced.size} ${if (unsynced.size == 1) "entry is" else "entries are"} not in Health Connect",
                            color = colors.warning, style = MaterialTheme.typography.titleSmall)
                        if (days.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState())) {
                            days.forEach { affected ->
                                TextButton(enabled = !action.busy, onClick = { onOpenAffectedDay(affected) }) {
                                    Text(affected.format(DateTimeFormatter.ofPattern("EEE, d MMM")))
                                }
                            }
                        }
                        TextButton(enabled = !action.busy && unsynced.isNotEmpty(), onClick = { vm.retryAll(day) }) { Text("Retry all") }
                    }
                }
                item(key = "day-totals") { FoodLogTotals(logged) }
                if (logged.isEmpty()) item(key = "empty-log") { Text("Nothing logged for this day. Tell the chat what you ate, or tap + to add food.", color = colors.muted) }
                val meals = foodLogMeals(logged)
                meals.forEachIndexed { index, (meal, entries) ->
                    item(key = "meal:${meal.key}") {
                        Column {
                            // LK-33: lazy-list 12dp gap + 12dp inset = 24dp between meal groups.
                            if (index > 0) Spacer(Modifier.height(AhaarlySpacing.m))
                            Row(Modifier.fillMaxWidth().padding(end = 48.dp),
                                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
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
                        val writing = logSyncPending(entry.status, retry?.writing(entry.id) == true,
                            action.busy && action.status == "Syncing…")
                        LogEntryRow(entry, linked, clock, action.busy, writing, logIssues[entry.id], onEdit = { editing = entry },
                            onRemove = { vm.requestLogRemoval(entry, linked) }, onSaveFood = { onSaveEntry(entry.id) },
                            onOpenChat = origin?.let { { onOpenChat(it) } }, onRetry = { vm.retryLogEntry(day, entry) },
                            onAllow = requestNutritionPermission, onReview = { review = entry to entry },
                            insightFood = foods.firstOrNull { it.id == entry.my_food_id }?.food)
                    }
                }
                if (pending.isNotEmpty()) item(key = "removal-heading") { LogGroupHeading("Removal pending") }
                items(pending, key = { it.id }) { entry ->
                    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                        Text(entry.summary(), color = colors.warning)
                        val removing = retry?.removing(entry.id) == true
                        if (removing) ActivityStatusLine("Removing from Health Connect…", ActivityStatus.RUNNING,
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        else entry.sync_error?.let { Text(it, color = colors.muted) }
                        if (entry.sync_error == "Health Connect permission not granted") {
                            TextButton(enabled = !action.busy, onClick = requestNutritionPermission) { Text("Allow Health Connect") }
                        }
                        TextButton(enabled = !action.busy, onClick = { vm.retryLogRemoval(day, entry) }) { Text("Retry removal") }
                    }
                }
                // HC-19: Ahaarly records in Health Connect with no entry in this log.
                if (orphans.isNotEmpty()) item(key = "orphan-heading") {
                    LogGroupHeading("In Health Connect only", "Ahaarly wrote these, but they are not in this food log.")
                }
                items(orphans, key = { "orphan:${it.recordId}" }) { orphan ->
                    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
                        Text("${orphan.name} · ${orphan.time.format(clock)}" +
                            (orphan.kcal?.let { " · ${displayAmount(it, "kcal")} kcal" } ?: ""))
                        val recovery = orphanRecovery?.takeIf { it.day == day &&
                            it.record.recordId == orphan.recordId && it.kind == OrphanRecoveryKind.RESTORE }
                        if (recovery?.busy == true) ActivityStatusLine("Adding back to my log…", ActivityStatus.RUNNING)
                        recovery?.error?.let { ActivityStatusLine(it, ActivityStatus.FAILED) }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                            if (orphan.entry != null) TextButton(enabled = !action.busy, onClick = { vm.restoreOrphan(day, orphan) }) {
                                Text(if (recovery?.error != null && !recovery.stale) "Retry add back" else "Add back to my log")
                            }
                            TextButton(enabled = !action.busy, onClick = { vm.requestOrphanRemoval(day, orphan) }) { Text("Remove from Health Connect") }
                        }
                    }
                }
                if (others.isNotEmpty()) item(key = "other-heading") {
                    LogGroupHeading("Also in Health Connect", "${displayAmount(others.sumOf { it.kcal ?: 0.0 }, "kcal")} kcal from other apps")
                }
                items(others, key = { "other:${it.id}" }) { other ->
                    Text("${other.name} · ${other.source} · ${other.time.format(clock)}" +
                        (other.kcal?.let { " · ${displayAmount(it, "kcal")} kcal" } ?: ""))
                }
            }
            PinnedPageBar(dayLabel, list, onBack, subtitle = "Meals and totals for the day", modifier = Modifier.align(Alignment.TopCenter), actions = addFood)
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
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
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
        val issue = savedServingIssue(ref.food, quantity, unit)
        AlertDialog(onDismissRequest = { serving = null }, title = {
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
                FoodInitialTile(ref.food.name.orEmpty())
                Text(ref.food.label)
            }
        },
            text = { Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Text("Saved per ${ref.food.serving}")
                OutlinedTextField(amount, { amount = it }, colors = ahaarlyOutlinedFieldColors(), label = { Text("Amount eaten") }, singleLine = true,
                    isError = issue == SavedServingIssue.AMOUNT || issue == SavedServingIssue.NUTRITION)
                OutlinedTextField(unit, { unit = it }, colors = ahaarlyOutlinedFieldColors(), label = { Text("Unit") }, singleLine = true,
                    isError = issue == SavedServingIssue.UNIT || issue == SavedServingIssue.MEASURE)
                // LK-27: the first blocker sits beside Review, from the same check that gates it.
                issue?.let { Text(it.message, color = colors.warning, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            } }, confirmButton = { TextButton(enabled = issue == null,
                modifier = Modifier.semantics { issue?.let { stateDescription = it.message } }, onClick = {
                val row = if (issue == null) vm.manualFood(ref, day, requireNotNull(quantity), unit.trim()) else null
                if (row != null) {
                    review = null to row
                    serving = null
                }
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

internal enum class SavedServingIssue(val message: String) {
    DETAILS("Complete this food's required details in My Foods."),
    AMOUNT("Enter a positive amount eaten."),
    UNIT("Enter a unit."),
    MEASURE("Use the saved unit or its known weight or volume."),
    NUTRITION("Nutrition exceeds supported limits. Check the amount eaten."),
}

/** LK-27: one check explains and gates Review for a saved food serving. */
internal fun savedServingIssue(food: MyFood, amount: Double?, unit: String): SavedServingIssue? {
    if (food.issues().isNotEmpty()) return SavedServingIssue.DETAILS
    if (amount == null || amount <= 0.0) return SavedServingIssue.AMOUNT
    if (unit.isBlank()) return SavedServingIssue.UNIT
    if (food.portionRatio(amount, unit.trim()) == null) return SavedServingIssue.MEASURE
    val values = food.scale(amount, unit.trim()) ?: return SavedServingIssue.NUTRITION
    return SavedServingIssue.NUTRITION.takeIf {
        values.any { (key, value) -> NutrientCatalog[key]?.let { value.isFinite() && value in 0.0..it.max } != true }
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
        Column(Modifier.padding(AhaarlySpacing.l), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Text(displayAmount(summary.kcal, "kcal"), Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), color = colors.ink)
                Text("kcal", Modifier.alignByBaseline(), style = MaterialTheme.typography.labelMedium, color = colors.muted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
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
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (detail != null) Text(detail, color = LocalAhaarlyColors.current.muted)
    }
}

@Composable
private fun LogEntryRow(
    entry: FoodEntry, drink: DrinkEntry?, clock: DateTimeFormatter, busy: Boolean, writing: Boolean, issue: String?,
    onEdit: () -> Unit, onRemove: () -> Unit, onSaveFood: () -> Unit, onOpenChat: (() -> Unit)?,
    onRetry: () -> Unit, onAllow: () -> Unit, onReview: () -> Unit,
    insightFood: com.piyushdoorwar.ahaarly.core.model.MyFood? = null,
) {
    val colors = LocalAhaarlyColors.current
    var menuOpen by remember(entry.id) { mutableStateOf(false) }
    LaunchedEffect(busy) { if (busy) menuOpen = false }
    val retryable = entry.status == "confirmed" || entry.status == "sync_failed"
    val time = Instant.ofEpochMilli(entry.eaten_at).atOffset(ZoneOffset.ofTotalSeconds(entry.eaten_at_offset))
    val description = buildList {
        add("${displayAmount(entry.quantity, entry.unit)} ${entry.unit}")
        add(time.format(clock))
        if (drink != null) add("${displayAmount(drink.volumeMl, "mL")} mL fluid")
    }.joinToString(" · ")
    val macros = "P ${displayAmount(entry.protein_g, "g")} g  C ${displayAmount(entry.carbs_g, "g")} g  F ${displayAmount(entry.fat_g, "g")} g"
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Column(Modifier.weight(1f).heightIn(min = 48.dp).combinedClickable(enabled = !busy,
                onClickLabel = "Edit", onClick = onEdit, onLongClickLabel = "Show entry options",
                onLongClick = { menuOpen = true }).padding(vertical = AhaarlySpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    Text(entry.foodItem().recordName, Modifier.weight(1f).alignByBaseline(), maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = colors.ink, style = MaterialTheme.typography.bodyLarge)
                    Text("${displayAmount(entry.kcal, "kcal")} kcal", Modifier.alignByBaseline(), color = colors.ink,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), itemVerticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                        FoodSourceIcon(entry)
                        Text(description, color = colors.muted,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                    }
                    when {
                        writing -> ActivityStatusLine("Saving to Health Connect", ActivityStatus.RUNNING)
                        entry.status == "confirmed" -> ActivityStatusLine("Saved locally · Sync pending", ActivityStatus.WAITING)
                        entry.status == "sync_failed" -> StatusBadge("Not in Health Connect", colors.danger)
                    }
                }
                Text(macros, color = colors.muted, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                if (!writing) entry.sync_error?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
            }
            // LK-22: the info target must be a sibling, never nested inside Edit.
            insightFood?.let { FoodLabelInsights(it, compact = true) }
            val optionsOpener = remember { FocusRequester() }
            val optionsFocus = rememberModalFocusOwner()
            optionsFocus.RestoreWhenClosed(menuOpen)
            HeaderIcon(AppIcons.more, "Options for ${entry.name}", Modifier.focusRequester(optionsOpener), enabled = !busy,
                onClick = { optionsFocus.capture(optionsOpener); menuOpen = true })
            // LK-21: entry options open in the shared action sheet, like every other action list.
            if (menuOpen && !busy) ActionSheet(onDismiss = { menuOpen = false }, title = entry.name) {
                fun select(action: () -> Unit): () -> Unit = { menuOpen = false; action() }
                ActionSheetRow("Edit", onClick = select(onEdit))
                if (entry.source != "my_food") ActionSheetRow("Save to My Foods", onClick = select(onSaveFood))
                if (onOpenChat != null) ActionSheetRow("Open in chat", onClick = select(onOpenChat))
                if (retryable && !writing) ActionSheetRow("Retry sync", onClick = select(onRetry))
                ActionSheetRow("Remove", danger = true, onClick = select(onRemove))
            }
        }
        if (retryable || writing || entry.sync_error == "Health Connect permission not granted") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                if (retryable || writing) TextButton(enabled = !busy && !writing, onClick = onRetry) { Text("Retry sync") }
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
            OutlinedTextField(query, { query = it }, colors = ahaarlyOutlinedFieldColors(), label = { Text("Search My Foods") }, singleLine = true)
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                val list = foods.filter { folded(it.food.label + " " + it.food.aliases.joinToString(" ")).contains(folded(query)) }
                if (list.isEmpty()) Text("No matching saved foods.", Modifier.padding(top = AhaarlySpacing.s))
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
