package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.components.edgeBounce
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import com.piyushdoorwar.ahaarly.ui.components.AhaarlyFilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.dashboard.SourceStatus
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine
import com.piyushdoorwar.ahaarly.ui.day.DrinkProposalIssue
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import com.piyushdoorwar.ahaarly.data.db.DRINK_DELETING
import com.piyushdoorwar.ahaarly.data.db.DRINK_PENDING
import com.piyushdoorwar.ahaarly.data.db.DRINK_SYNCED
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.isLoggedDrink
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.components.TooltipIconButton
import com.piyushdoorwar.ahaarly.ui.components.RefreshActionIcon
import com.piyushdoorwar.ahaarly.ui.foods.SectionHeader
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel

internal val drinkClock: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
internal enum class DrinkEditorIssue(val message: String) {
    BOTTLE("Enter a bottle capacity greater than 0 and at most 100,000 mL."),
    AMOUNT(DrinkProposalIssue.AMOUNT.message),
    DATE(DrinkProposalIssue.DATE.message),
    TIME(DrinkProposalIssue.TIME.message),
    FUTURE(DrinkProposalIssue.FUTURE.message),
}

/** LK-27 / spec 17: the first blocker for Add or Edit drink; the same check gates Save. */
internal fun drinkEditorIssue(
    choosingBottle: Boolean, bottleMl: Double?, volumeMl: Double?, foodDay: LocalDate?, consumed: OffsetDateTime?, now: Instant,
): DrinkEditorIssue? = when {
    choosingBottle && !validDrinkMl(bottleMl) -> DrinkEditorIssue.BOTTLE
    !validDrinkMl(volumeMl) -> DrinkEditorIssue.AMOUNT
    foodDay == null -> DrinkEditorIssue.DATE
    consumed == null -> DrinkEditorIssue.TIME
    consumed.toInstant().isAfter(now) -> DrinkEditorIssue.FUTURE
    else -> null
}

private enum class DrinkType {
    WATER, COFFEE, OTHER;
    val label get() = when (this) {
        WATER -> "Water"
        COFFEE -> "Coffee or tea"
        OTHER -> "Other nonalcoholic drink"
    }
}

@Composable
internal fun DrinkQuickAdd(
    vm: DashboardViewModel, date: LocalDate, today: LocalDate, zone: ZoneId, settings: Settings?,
    iconOnly: Boolean = false,
    /** DH-31: the Dashboard's Add drink also opens for a water reminder tap. */
    openOnRequest: Boolean = false,
) {
    var add by rememberSaveable(date.toString()) { mutableStateOf(false) }
    val action by vm.action.collectAsStateWithLifecycle()
    val open = { vm.clearError(); add = true }
    if (openOnRequest) {
        val requested by vm.addDrinkRequest.collectAsStateWithLifecycle()
        androidx.compose.runtime.LaunchedEffect(requested) {
            if (requested) {
                vm.consumeAddDrinkRequest()
                open()
            }
        }
    }
    if (iconOnly) TooltipIconButton(AppIcons.add, "Add drink", enabled = !action.busy, onClick = open)
    else PrimaryButton(onClick = open, enabled = !action.busy) {
        Icon(painterResource(AppIcons.add), null, Modifier.size(18.dp))
        Text("Add drink", Modifier.padding(start = AhaarlySpacing.s))
    }
    if (add) DrinkEditor(vm, date, today, zone, settings, null) { add = false }
}

@Composable
internal fun DrinkLogScreen(
    vm: DashboardViewModel, date: LocalDate, today: LocalDate, zone: ZoneId, drinks: List<DrinkEntry>,
    external: List<ExternalDrink>, settings: Settings?, status: SourceStatus?,
    back: () -> Unit, connect: () -> Unit, retry: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val action by vm.action.collectAsStateWithLifecycle()
    val shown = drinks.filter { it.isLoggedDrink() || it.status == DRINK_DELETING }
    var editing by remember(date) { mutableStateOf<DrinkEntry?>(null) }
    var deleting by remember(date) { mutableStateOf<DrinkEntry?>(null) }
    var syncReview by remember(date) { mutableStateOf<List<DrinkEntry>?>(null) }

    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionHeader("Drinks", back)
        LazyColumn(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().edgeBounce(), contentPadding = PaddingValues(AhaarlySpacing.l),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            item {
                DashboardCard(date.format(dashboardDate), AppIcons.drink, headerActions = {
                    if (settings?.hydrationSync == true) RefreshActionIcon("Sync existing drinks", "Checking drinks to sync",
                        action.checkingExisting, enabled = !action.busy) { vm.loadExistingDrinks { syncReview = it } }
                    DrinkQuickAdd(vm, date, today, zone, settings, iconOnly = true)
                }) {
                    if (shown.none { it.isLoggedDrink() } && external.isEmpty()) DashboardNote("No drinks logged. Tap + to add one.")
                    val water = shown.filter { it.isLoggedDrink() && it.plainWater }.sumOf { it.volumeMl }
                    DashboardNote("${displayAmount(water, "mL")} mL plain water logged in Ahaarly")
                    action.status?.let { ActivityStatusLine(it, ActivityStatus.RUNNING) }
                    action.error?.let { Text(it, color = colors.warning) }
                }
            }
            items(shown, key = { it.id }) { row ->
                DashboardCard(row.label, AppIcons.drink, headerActions = {
                    if (row.isLoggedDrink()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                            TooltipIconButton(AppIcons.edit, "Edit ${row.label}", enabled = !action.busy) {
                                vm.clearError()
                                editing = row
                            }
                            TooltipIconButton(AppIcons.delete, "Delete ${row.label}",
                                tint = colors.danger, enabled = !action.busy) { deleting = row }
                        }
                    }
                }) {
                    Text("${displayAmount(row.volumeMl, "mL")} mL · ${row.loggedTime()} · Ahaarly")
                    when (row.status) {
                        DRINK_SYNCED -> ActivityStatusLine("Synced to Health Connect", ActivityStatus.DONE)
                        DRINK_PENDING, DRINK_DELETING -> {
                            val error = row.syncError
                            ActivityStatusLine(error ?: if (settings?.hydrationSync == true) "Health Connect update pending"
                                else "Health Connect update paused", if (error == null) ActivityStatus.WAITING else ActivityStatus.FAILED)
                            if (settings?.hydrationSync == true) {
                                DashboardOutlineAction(AppIcons.refresh, "Retry sync", enabled = !action.busy) {
                                    vm.retryDrink(row.id)
                                }
                            }
                        }
                    }
                    if (row.foodEntryId != null) Text("Linked to Food log", color = colors.muted)
                }
            }
            items(external.sortedBy { it.time }) { record ->
                DashboardCard(record.source) {
                    Text("${displayAmount(record.volume, "mL")} mL · ${record.time.atZone(zone).toLocalTime().format(drinkClock)}")
                    Text("Health Connect", color = colors.muted)
                }
            }
            item {
                DashboardActions {
                    SourceMessage(DashboardSource.HYDRATION, status, connect, retry, showConnected = true)
                }
            }
        }
    }

    editing?.let { DrinkEditor(vm, date, today, zone, settings, it) { editing = null } }
    deleting?.let { row ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete drink?") },
            text = { Text("${row.label} · ${displayAmount(row.volumeMl, "mL")} mL · $date at ${row.loggedTime()}") },
            confirmButton = { TextButton(onClick = { vm.deleteDrink(row); deleting = null }) { Text("Delete", color = colors.danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
    syncReview?.let { rows ->
        AlertDialog(onDismissRequest = { syncReview = null }, title = { Text("Sync existing drinks") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                if (rows.isEmpty()) Text("All eligible drinks are already synced.")
                rows.forEach {
                    val operation = if (it.status == DRINK_DELETING) "Remove" else "Save"
                    Text("$operation ${it.label} · ${displayAmount(it.volumeMl, "mL")} mL · ${it.date} ${it.loggedTime()}")
                }
            } },
            confirmButton = { TextButton(onClick = { vm.syncExisting(rows); syncReview = null }, enabled = rows.isNotEmpty()) { Text("Sync") } },
            dismissButton = { TextButton(onClick = { syncReview = null }) { Text("Cancel") } })
    }
}

private fun DrinkEntry.loggedTime(): String =
    Instant.ofEpochMilli(consumedAt).atOffset(ZoneOffset.ofTotalSeconds(offsetSeconds)).toLocalTime().format(drinkClock)

@Composable
private fun DrinkEditor(
    vm: DashboardViewModel, date: LocalDate, today: LocalDate, zone: ZoneId, settings: Settings?,
    original: DrinkEntry?, close: () -> Unit,
) {
    val action by vm.action.collectAsStateWithLifecycle()
    val id = rememberSaveable(original?.id) { original?.id ?: RecordIds.new() }
    var attemptedSave by remember(id) { mutableStateOf(false) }
    var type by remember(original) { mutableStateOf(when {
        original == null || original.plainWater -> DrinkType.WATER
        else -> DrinkType.OTHER
    }) }
    var label by remember(original) { mutableStateOf(original?.label.orEmpty()) }
    var amount by remember(original) { mutableStateOf(original?.volumeMl?.toBigDecimal()?.stripTrailingZeros()?.toPlainString().orEmpty()) }
    var drinkDate by remember(original) { mutableStateOf(date.toString()) }
    var time by remember(original) { mutableStateOf(original?.loggedTime().orEmpty()) }
    var choosingBottle by remember { mutableStateOf(false) }
    var rememberBottle by remember { mutableStateOf(false) }
    var bottle by remember(settings?.dashboard?.bottleMl) {
        mutableStateOf(settings?.dashboard?.bottleMl?.toBigDecimal()?.stripTrailingZeros()?.toPlainString().orEmpty())
    }
    var half by remember { mutableStateOf(false) }
    val displayName = when (type) {
        DrinkType.WATER -> "Water"
        DrinkType.COFFEE, DrinkType.OTHER -> label.trim().ifBlank { type.label }
    }
    val parsedBottle = bottle.trim().toDoubleOrNull()
    val volume = if (choosingBottle) parsedBottle?.let { if (half) it / 2 else it } else amount.trim().toDoubleOrNull()
    val parsedDate = runCatching { LocalDate.parse(drinkDate.trim()) }.getOrNull()
    val parsedTime = runCatching { LocalTime.parse(time.trim()) }.getOrNull()
    val now = Instant.now()
    val consumed = when {
        original != null && time == original.loggedTime() && parsedDate?.toString() == original.date ->
            Instant.ofEpochMilli(original.consumedAt).atOffset(ZoneOffset.ofTotalSeconds(original.offsetSeconds))
        parsedTime != null && parsedDate != null -> EntryTime.resolve(parsedDate, parsedTime, MealType.UNKNOWN, now, zone).toOffsetDateTime()
        time.isBlank() && parsedDate == today -> now.atZone(zone).toOffsetDateTime()
        else -> null
    }
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val issue = drinkEditorIssue(choosingBottle, parsedBottle, volume, parsedDate, consumed, now)
    val valid = issue == null
    AlertDialog(
        onDismissRequest = { if (!action.busy) close() },
        title = { Text(if (original == null) "Add drink" else "Edit drink") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    DrinkType.entries.forEach { option ->
                        AhaarlyFilterChip(type == option, { type = option; label = "" }, { ChipLabel(option.label) }, enabled = !action.busy)
                    }
                }
                if (type != DrinkType.WATER) {
                    OutlinedTextField(label, { label = it.take(80) }, singleLine = true, colors = ahaarlyOutlinedFieldColors(), label = { Text("Drink name") }, enabled = !action.busy)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    AhaarlyFilterChip(!choosingBottle && amount == "250", { choosingBottle = false; amount = "250" }, { ChipLabel("250 mL") }, enabled = !action.busy)
                    AhaarlyFilterChip(choosingBottle, {
                        choosingBottle = true
                        if (settings?.dashboard?.bottleMl == null) rememberBottle = true
                    }, { ChipLabel("My bottle") }, enabled = !action.busy)
                    AhaarlyFilterChip(!choosingBottle && amount != "250", { choosingBottle = false }, { ChipLabel("Custom amount") }, enabled = !action.busy)
                }
                if (choosingBottle) {
                    OutlinedTextField(bottle, { bottle = it; rememberBottle = true }, singleLine = true,
                        colors = ahaarlyOutlinedFieldColors(), label = { Text("Bottle capacity in mL") }, keyboardOptions = decimal, enabled = !action.busy,
                        isError = bottle.isNotBlank() && issue == DrinkEditorIssue.BOTTLE)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        AhaarlyFilterChip(!half, { half = false }, { ChipLabel("Full bottle") }, enabled = !action.busy)
                        AhaarlyFilterChip(half, { half = true }, { ChipLabel("Half bottle") }, enabled = !action.busy)
                    }
                } else {
                    OutlinedTextField(amount, { amount = it }, singleLine = true, colors = ahaarlyOutlinedFieldColors(), label = { Text("Amount drunk in mL") },
                        keyboardOptions = decimal, enabled = !action.busy, isError = amount.isNotBlank() && issue == DrinkEditorIssue.AMOUNT)
                }
                if (original != null) OutlinedTextField(drinkDate, { drinkDate = it }, singleLine = true,
                    colors = ahaarlyOutlinedFieldColors(), label = { Text("Food day (YYYY-MM-DD)") }, enabled = !action.busy, isError = parsedDate == null || parsedDate > today)
                OutlinedTextField(time, { time = it }, singleLine = true,
                    colors = ahaarlyOutlinedFieldColors(), label = { Text(if (date == today) "Time (HH:mm, defaults to now)" else "Time (HH:mm)") },
                    enabled = !action.busy, isError = time.isNotBlank() && (consumed == null || consumed.toInstant().isAfter(now)))
                if (valid) Text("$displayName · ${displayAmount(requireNotNull(volume), "mL")} mL · $parsedDate at " +
                    requireNotNull(consumed).toLocalTime().format(drinkClock))
                if (original?.foodEntryId != null && valid &&
                    (parsedDate?.toString() != original.date || original.consumedAt != requireNotNull(consumed).toInstant().toEpochMilli())
                ) Text("This also updates the linked Food log entry's date and time.")
                if (settings?.hydrationSync == true) Text("Saves to Ahaarly and syncs to Health Connect.")
                if (attemptedSave && !action.busy) action.error?.let { Text(it, color = LocalAhaarlyColors.current.warning) }
                if (issue != null && !action.busy) Text(issue.message, color = LocalAhaarlyColors.current.muted,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !action.busy,
                modifier = Modifier.semantics { issue?.let { stateDescription = it.message } }, onClick = {
                val at = requireNotNull(consumed)
                val row = DrinkEntry(id, requireNotNull(parsedDate).toString(), at.toInstant().toEpochMilli(), at.offset.totalSeconds,
                    displayName, type == DrinkType.WATER, requireNotNull(volume), original?.foodEntryId,
                    original?.proposalMessageId, syncVersion = original?.syncVersion ?: 1)
                attemptedSave = true
                vm.saveDrink(row, parsedBottle.takeIf { choosingBottle && rememberBottle }, close)
            }) { Text(if (attemptedSave && action.savingLocally) "Saving…" else "Save") }
        },
        dismissButton = { TextButton(onClick = close, enabled = !action.busy) { Text("Cancel") } },
    )
}
