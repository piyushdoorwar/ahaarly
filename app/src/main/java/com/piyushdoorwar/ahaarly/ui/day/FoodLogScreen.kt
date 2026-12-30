package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.nutrition.OtherSources
import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.components.LoadingBlocks
import com.piyushdoorwar.ahaarly.ui.components.settlesIn
import com.piyushdoorwar.ahaarly.ui.components.LoadingRows
import kotlinx.coroutines.flow.Flow
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import com.piyushdoorwar.ahaarly.ui.components.edgeBounce
import com.piyushdoorwar.ahaarly.ui.components.FoodLabelInsights
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.health.HealthConnectBusy
import com.piyushdoorwar.ahaarly.core.health.NutritionRetrySelection
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.data.db.MealMove
import com.piyushdoorwar.ahaarly.data.db.ReviewedFoodEdit
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.displayAmount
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
import com.piyushdoorwar.ahaarly.ui.components.FoodTabSwitch
import com.piyushdoorwar.ahaarly.ui.components.FoodSourceIcon
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.IconTile
import com.piyushdoorwar.ahaarly.ui.components.listRowMotion
import com.piyushdoorwar.ahaarly.ui.components.EmptyDrawing
import com.piyushdoorwar.ahaarly.ui.components.EmptyState
import com.piyushdoorwar.ahaarly.ui.components.MealPhotoThumbnail
import com.piyushdoorwar.ahaarly.ui.components.FoodInitialTile
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.components.StatusBadge
import com.piyushdoorwar.ahaarly.ui.components.icon
import com.piyushdoorwar.ahaarly.ui.components.PinnedPageBar
import com.piyushdoorwar.ahaarly.ui.components.pageBand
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
    /** FL-21: today's chat is showing the copied entry for review. */
    onLoggedAgain: () -> Unit,
) {
    val today by vm.today.collectAsStateWithLifecycle()
    // FL-23: null until the phone has read this day, so an unread day is never shown as an empty one.
    val log: Flow<List<FoodEntry>?> = remember(day) { vm.log(day) }
    val read by log.collectAsStateWithLifecycle(null)
    val rows = read.orEmpty()
    val linkedDrinks by remember(day) { vm.linkedDrinks(day) }.collectAsStateWithLifecycle(emptyList())
    val origins by remember(day) { vm.logOrigins(day) }.collectAsStateWithLifecycle(emptyList())
    val photos by remember(day) { vm.logPhotos(day) }.collectAsStateWithLifecycle(emptyMap())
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
    var editing by com.piyushdoorwar.ahaarly.ui.components.rememberOpenRow<FoodEntry>(day.toString()) // QR-04
    // FL-20: the meal whose options, move or removal is open.
    var options by remember(day) { mutableStateOf<MealType?>(null) }
    var moving by remember(day) { mutableStateOf<MealType?>(null) }
    var removing by remember(day) { mutableStateOf<MealType?>(null) }
    var moveReview by remember(day) { mutableStateOf<List<ReviewedFoodEdit>?>(null) }
    var editingMove by remember(day) { mutableStateOf<ReviewedFoodEdit?>(null) }
    // HC-21: an entry about to take the values Health Connect holds.
    var adopting by remember(day) { mutableStateOf<Triple<FoodEntry, FoodEntry, LogDifference>?>(null) }
    var review by remember(day) { mutableStateOf<Pair<FoodEntry?, FoodEntry>?>(null) }
    // LK-92: shown times follow the phone's 12 or 24-hour setting.
    val clock = remember { com.piyushdoorwar.ahaarly.ui.components.AppClock.format }

    LifecycleResumeEffect(day) {
        vm.showDay(day)
        onPauseOrDispose { vm.hideDay(day) }
    }
    com.piyushdoorwar.ahaarly.ui.components.EndsWait(FOOD_LOG_WAIT, day)
    val list = rememberLazyListState()
    val dayLabel = foodLogDayLabel(day, today)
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
            // LK-103: the day fades in once, after its placeholder; a refresh changes it in place.
            val settle = Modifier.settlesIn(read == null)
            LazyColumn(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().edgeBounce(), state = list,
                // No list spacing: a meal card's entries touch (LK-115), so other items carry their own gap.
                contentPadding = PaddingValues(start = AhaarlySpacing.l, end = AhaarlySpacing.l, bottom = AhaarlySpacing.xl)) {
                val gap = Modifier.padding(top = AhaarlySpacing.m)
                // NV-05: the header names the day; the switch to My Foods sits at the top.
                pageBand(dayLabel, "Meals and totals for the day", onBack)
                item(key = "food-switch") { FoodTabSwitch(myFoods = false, onFoodLog = {}, onMyFoods = onMyFoods, modifier = gap) }
                // HC-20: entries on any day that are not in Health Connect, with one retry for all of them.
                if (unsynced.isNotEmpty() || retry?.pending == true && retry.all) item(key = "sync-banner") {
                    val days = otherAffectedDays(unsynced.map(FoodEntry::date), day)
                    Column(gap, verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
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
                if (read == null) item(key = "loading") { LoadingBlocks("Food log", listOf(112.dp) + LoadingRows, gap) }
                else item(key = "day-totals") { Box(gap.then(settle)) { FoodLogTotals(logged) } }
                // LK-61: one drawing above one line; FL-13 still holds, so no Add action.
                if (read != null && logged.isEmpty()) item(key = "empty-log") {
                    Box(gap.then(settle)) { EmptyState(EmptyDrawing.FOOD_LOG, "Nothing logged. Tell the chat what you ate.") }
                }
                val meals = foodLogMeals(logged)
                meals.forEach { (meal, entries) ->
                    // LK-115: one ruled card per meal, drawn in slices so each entry stays a lazy item (LK-69).
                    item(key = "meal:${meal.key}") {
                        Row(listRowMotion().then(gap).then(settle).fillMaxWidth().mealCardSlice(first = true, last = false)
                            .padding(start = AhaarlySpacing.m, end = AhaarlySpacing.xs, top = AhaarlySpacing.xs, bottom = AhaarlySpacing.xs),
                            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
                            IconTile(meal.icon()) // LK-59: a meal header leads with the tile
                            Text(meal.label, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                            Text("${displayAmount(entries.sumOf(FoodEntry::kcal), "kcal")} kcal", color = colors.muted,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                            val opener = remember { FocusRequester() }
                            val focus = rememberModalFocusOwner()
                            focus.RestoreWhenClosed(options == meal)
                            HeaderIcon(AppIcons.more, "${meal.label} options", Modifier.focusRequester(opener),
                                onClick = { focus.capture(opener); options = meal })
                        }
                    }
                    items(entries, key = { it.id }) { entry ->
                        val linked = linkedDrinks.firstOrNull { it.foodEntryId == entry.id && it.status != DRINK_DELETING }
                        val origin = origins.firstOrNull { it.id == entry.proposal_message_id }
                        val writing = logSyncPending(entry.status, retry?.writing(entry.id) == true,
                            action.busy && action.status == "Syncing…")
                        // LK-69: rows open and close in place.
                        Box(listRowMotion().then(settle).fillMaxWidth().mealCardSlice(first = false, last = entry.id == entries.last().id)
                            .padding(start = AhaarlySpacing.m, end = AhaarlySpacing.xs, top = AhaarlySpacing.m, bottom = AhaarlySpacing.m)) {
                        LogEntryRow(entry, linked, clock, action.busy, writing, logIssues[entry.id], onEdit = { editing = entry },
                            onLogAgain = { vm.logAgainToday(listOf(entry.id), onLoggedAgain) },
                            onRemove = { vm.removeFromLog(entry, linked) }, onSaveFood = { onSaveEntry(entry.id) },
                            onOpenChat = origin?.let { { onOpenChat(it) } }, onRetry = { vm.retryLogEntry(day, entry) },
                            onAllow = requestNutritionPermission, onReview = { review = entry to entry },
                            onUseHealthValues = logIssues[entry.id]?.heldEntry(entry)?.let { held -> { adopting = Triple(entry, held, requireNotNull(logIssues[entry.id])) } },
                            insightFood = foods.firstOrNull { it.id == entry.my_food_id }?.food,
                            photo = entry.proposal_message_id?.let(photos::get))
                        }
                    }
                }
                if (pending.isNotEmpty()) item(key = "removal-heading") { Box(gap) { LogGroupHeading("Removal pending") } }
                items(pending, key = { it.id }) { entry ->
                    Column(gap, verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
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
                    Box(gap) { LogGroupHeading("In Health Connect only", "Ahaarly wrote these, but they are not in this food log.") }
                }
                items(orphans, key = { "orphan:${it.recordId}" }) { orphan ->
                    Column(gap, verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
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
                    Box(gap) { LogGroupHeading("Also in Health Connect", OtherSources.line(
                        "${displayAmount(others.sumOf { it.kcal ?: 0.0 }, "kcal")} kcal", others.map { it.source })) }
                }
                // HC-14: the heading already says Health Connect and names the app.
                items(others, key = { "other:${it.id}" }) { other ->
                    Row(gap.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(other.name + (other.kcal?.let { " · ${displayAmount(it, "kcal")} kcal" } ?: ""), Modifier.weight(1f))
                        Text(other.time.format(clock), color = colors.muted,
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
            PinnedPageBar(dayLabel, list, onBack, subtitle = "Meals and totals for the day", modifier = Modifier.align(Alignment.TopCenter))
        }
    }
    orphanRecovery?.takeIf { it.day == day && it.kind == OrphanRecoveryKind.REMOVE }?.let { attempt ->
        AskDialog(onDismissRequest = { vm.dismissOrphanRemoval(day, attempt.record.recordId) },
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
    fun linked(entry: FoodEntry) = linkedDrinks.firstOrNull { it.foodEntryId == entry.id && it.status != DRINK_DELETING }
    fun entriesOf(meal: MealType?) = foodLogMeals(logged).firstOrNull { it.first == meal }?.second.orEmpty()
    options?.let { meal ->
        val entries = entriesOf(meal)
        val writing = action.busy || entries.any { logSyncPending(it.status, retry?.writing(it.id) == true, false) }
        val wait = "Wait for Health Connect to finish.".takeIf { writing }
        fun select(act: () -> Unit): () -> Unit = { options = null; act() }
        if (entries.isEmpty()) { options = null } else ActionSheet(onDismiss = { options = null }, title = meal.label) {
            ActionSheetRow("Log again", detail = wait, enabled = !writing, onClick = select { vm.logAgainToday(entries.map(FoodEntry::id), onLoggedAgain) })
            ActionSheetRow("Move meal", detail = wait, enabled = !writing, onClick = select { moving = meal })
            ActionSheetRow("Remove meal", detail = wait, enabled = !writing, icon = AppIcons.delete, danger = true, onClick = select { removing = meal })
        }
    }
    moving?.let { meal ->
        val entries = entriesOf(meal)
        if (entries.isEmpty()) { moving = null } else MoveMealSheet(meal, entries, today, onDismiss = { moving = null }) { moved ->
            moving = null
            moveReview = entries.zip(moved).map { (from, to) -> ReviewedFoodEdit(from, to, linked(from)) }
        }
    }
    moveReview?.takeIf { editingMove == null }?.let { edits ->
        ReviewSheet(edits.map { it.proposed }, onDismiss = { moveReview = null },
            onEdit = { row -> editingMove = edits.first { it.proposed.id == row.id } },
            onApprove = { vm.moveMeal(edits) { moveReview = null } }, enabled = !action.busy,
            editOriginals = edits.associate { it.original.id to it.original },
            revisedDrinks = edits.mapNotNull { edit -> edit.drink?.withFoodEdit(edit.original, edit.proposed)?.takeUnless { it == edit.drink } },
            hydrationSync = hydrationSync, saving = action.savingLocally, saveError = action.error)
    }
    editingMove?.let { edit ->
        FoodEditor(edit.proposed, onDismiss = { editingMove = null }, onSave = { row ->
            moveReview = moveReview?.map { if (it.proposed.id == row.id) it.copy(proposed = row) else it }
            editingMove = null
        })
    }
    removing?.let { meal ->
        val entries = entriesOf(meal)
        if (entries.isEmpty()) { removing = null } else AskDialog(onDismissRequest = { removing = null }, title = { Text("Remove ${meal.label}?") },
            text = { Text("${MealMove.names(entries)} will leave your log and Health Connect.") },
            confirmButton = { TextButton(enabled = !action.busy, onClick = {
                removing = null
                vm.removeMeal(meal, entries.map { it to linked(it) })
            }) { Text("Remove", color = colors.danger) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } })
    }
    adopting?.let { (original, held, seen) ->
        ReviewSheet(listOf(held), onDismiss = { adopting = null }, onEdit = {}, editable = false,
            onApprove = { vm.useHealthValues(day, original, held, seen) { adopting = null } }, enabled = !action.busy,
            editOriginals = mapOf(original.id to original), hydrationSync = hydrationSync,
            saving = action.savingLocally, saveError = action.error)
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
}

internal enum class SavedServingIssue(val message: String) {
    DETAILS("Complete this food's required details in My Foods."),
    AMOUNT("Enter an amount eaten above 0, up to 100,000."),
    UNIT("Enter a unit."),
    MEASURE("Use the saved unit or its known weight or volume."),
    NUTRITION("Nutrition exceeds supported limits. Check the amount eaten."),
}

/** LK-27: one check explains and gates Review for a saved food serving. */
internal fun savedServingIssue(food: MyFood, amount: Double?, unit: String): SavedServingIssue? {
    if (food.issues().isNotEmpty()) return SavedServingIssue.DETAILS
    if (amount == null || !com.piyushdoorwar.ahaarly.core.text.TextLimit.validFoodAmount(amount)) return SavedServingIssue.AMOUNT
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
                // LK-114: the day's energy is read first.
                Text(displayAmount(summary.kcal, "kcal"), Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"), color = colors.ink)
                Text("kcal", Modifier.alignByBaseline(), style = MaterialTheme.typography.labelSmall, color = colors.muted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                // LK-114: protein, carbs and fat carry their chart series dot.
                val series = listOf(colors.series3, colors.series1, colors.series2)
                macros.forEachIndexed { index, (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(series[index], CircleShape))
                            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.muted)
                        }
                        Text("${displayAmount(value, "g")} g", color = colors.ink,
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
    }
}

/**
 * LK-115: one slice of a meal card (`surface`, 1dp `border`, 16dp radius). The heading takes the
 * top corners and the last entry the bottom ones; every entry draws the line above itself.
 */
@Composable
private fun Modifier.mealCardSlice(first: Boolean, last: Boolean): Modifier {
    val colors = LocalAhaarlyColors.current
    val radius = MaterialTheme.shapes.large.topStart
    return drawBehind {
        val corner = radius.toPx(size, this)
        val line = 1.dp.toPx()
        // An edge that is not this slice's own is drawn outside it and clipped away.
        val top = if (first) line / 2 else -2 * corner
        val bottom = if (last) size.height - line / 2 else size.height + 2 * corner
        val topLeft = Offset(line / 2, top)
        val card = Size(size.width - line, bottom - top)
        clipRect {
            drawRoundRect(colors.surface, topLeft, card, CornerRadius(corner))
            drawRoundRect(colors.border, topLeft, card, CornerRadius(corner), style = Stroke(line))
            if (!first) drawRect(colors.border, size = Size(size.width, line))
        }
    }
}

/** FL-20: where the whole meal goes; the review with every entry before and after follows. */
@Composable
private fun MoveMealSheet(meal: MealType, entries: List<FoodEntry>, today: LocalDate, onDismiss: () -> Unit, onReview: (List<FoodEntry>) -> Unit) {
    var target by remember { mutableStateOf(meal) }
    var date by remember { mutableStateOf(entries.first().date) }
    val zone = java.time.ZoneId.systemDefault()
    val moved = remember(entries, target, date) { MealMove.move(entries, target, LocalDate.parse(date), zone) }
    val issue = MealMove.issue(entries, moved, Instant.now())
    ActionSheet(onDismiss = onDismiss, title = "Move ${meal.label}") {
        Column(Modifier.padding(horizontal = AhaarlySpacing.l), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                MealType.choices.forEach { type ->
                    com.piyushdoorwar.ahaarly.ui.components.AhaarlyFilterChip(selected = target == type, onClick = { target = type },
                        label = { com.piyushdoorwar.ahaarly.ui.components.ChipLabel(type.label) })
                }
            }
            com.piyushdoorwar.ahaarly.ui.components.PickedDateField("Food date", date, { date = it }, max = today, modifier = Modifier.fillMaxWidth())
            if (issue == MealMove.LATER) Text(issue, color = LocalAhaarlyColors.current.warning, style = MaterialTheme.typography.bodySmall)
            com.piyushdoorwar.ahaarly.ui.components.PrimaryButton(onClick = { onReview(moved) }, enabled = issue == null,
                modifier = Modifier.fillMaxWidth().semantics { issue?.let { stateDescription = it } }) { Text("Review") }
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
    entry: FoodEntry, drink: DrinkEntry?, clock: DateTimeFormatter, busy: Boolean, writing: Boolean, issue: LogDifference?,
    onEdit: () -> Unit, onLogAgain: () -> Unit, onRemove: () -> Unit, onSaveFood: () -> Unit, onOpenChat: (() -> Unit)?,
    onRetry: () -> Unit, onAllow: () -> Unit, onReview: () -> Unit, onUseHealthValues: (() -> Unit)? = null,
    insightFood: com.piyushdoorwar.ahaarly.core.model.MyFood? = null,
    photo: java.io.File? = null,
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
            // LK-60: the user's own meal photo, or the lettered tile, so every name starts on one edge.
            Box(Modifier.padding(top = AhaarlySpacing.xs)) {
                if (photo != null) MealPhotoThumbnail(photo, 40.dp) else FoodInitialTile(entry.foodItem().recordName)
            }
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
                        entry.sync_error == HealthConnectBusy.MESSAGE -> ActivityStatusLine(HealthConnectBusy.MESSAGE, ActivityStatus.WAITING)
                        entry.status == "confirmed" -> ActivityStatusLine("Saved locally · Sync pending", ActivityStatus.WAITING)
                        entry.status == "sync_failed" -> StatusBadge("Not in Health Connect", colors.danger)
                    }
                }
                Text(macros, Modifier.semantics { contentDescription = com.piyushdoorwar.ahaarly.core.format.Spoken.macros(
                    entry.protein_g, entry.carbs_g, entry.fat_g, showFiber = false) },
                    color = colors.muted, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                if (!writing) entry.sync_error?.takeIf { it != HealthConnectBusy.MESSAGE }?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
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
                // FL-21: at most five. Retry sync sits beside the failed status, where the problem shows.
                ActionSheetRow("Edit", onClick = select(onEdit))
                ActionSheetRow("Log again", onClick = select(onLogAgain))
                if (entry.source != "my_food") ActionSheetRow("Save to My Foods", onClick = select(onSaveFood))
                if (onOpenChat != null) ActionSheetRow("Open in chat", onClick = select(onOpenChat))
                ActionSheetRow("Remove", icon = AppIcons.delete, danger = true, onClick = select(onRemove))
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
            // HC-21, FL-22: the mark opens what can be done about it; closing the sheet changes nothing.
            var settling by remember(entry.id) { mutableStateOf(false) }
            LaunchedEffect(busy) { if (busy) settling = false }
            TextButton(enabled = !busy, onClick = { settling = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(issue.mark, color = colors.warning)
                Icon(painterResource(AppIcons.next), null, Modifier.size(17.dp), tint = colors.warning)
            }
            if (settling && !busy) ActionSheet(onDismiss = { settling = false }, title = issue.mark) {
                fun select(action: () -> Unit): () -> Unit = { settling = false; action() }
                if (issue.missing) {
                    ActionSheetRow("Save it again", "Writes ${entry.name} to Health Connect after a review.", onClick = select(onReview))
                    ActionSheetRow("Remove from my log", icon = AppIcons.delete, danger = true, onClick = select(onRemove))
                } else {
                    ActionSheetRow("Keep Ahaarly's values", "Writes them to Health Connect again after a review.", onClick = select(onReview))
                    ActionSheetRow("Use Health Connect's values", if (onUseHealthValues == null) "Health Connect's values are not complete enough to use."
                        else "Changes this entry's nutrition after a review.", enabled = onUseHealthValues != null,
                        onClick = select { onUseHealthValues?.invoke() })
                }
            }
        }
    }
}
