package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.ui.components.LimitedTextField
import com.piyushdoorwar.ahaarly.core.text.TextLimit
import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import com.piyushdoorwar.ahaarly.ui.components.FormSheet
import com.piyushdoorwar.ahaarly.ui.components.edgeBounce
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.foundation.verticalScroll
import com.piyushdoorwar.ahaarly.ui.components.AhaarlyFilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.chat.DrinkChange
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardPreferences
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.dashboard.DrinkTurn
import com.piyushdoorwar.ahaarly.core.dashboard.SourceStatus
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.format.NumberText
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
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel

/** LK-92: drink times follow the phone's 12 or 24-hour setting. */
internal val drinkClock: DateTimeFormatter get() = com.piyushdoorwar.ahaarly.ui.components.AppClock.format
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

/**
 * LK-99, NC-19: when a drink was drunk. With no [time] it is now on today's date, and the moment the sheet was
 * [opened] when the day has turned since; any other day needs a time (DH-10).
 */
internal fun drinkMoment(day: LocalDate?, time: LocalTime?, opened: ZonedDateTime, now: ZonedDateTime): ZonedDateTime? = when {
    day == null -> null
    time != null -> EntryTime.resolve(day, time, MealType.UNKNOWN, now.toInstant(), now.zone)
    day == now.toLocalDate() -> now
    day == opened.toLocalDate() -> opened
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
) {
    // NC-19: the sheet keeps the date it opened with, also over midnight.
    var adding by rememberSaveable { mutableStateOf<String?>(null) }
    val action by vm.action.collectAsStateWithLifecycle()
    val open = { vm.clearError(); adding = date.toString() }
    if (iconOnly) TooltipIconButton(AppIcons.add, "Add drink", enabled = !action.busy, onClick = open)
    else PrimaryButton(onClick = open, enabled = !action.busy) {
        Icon(painterResource(AppIcons.add), null, Modifier.size(18.dp))
        Text("Add drink", Modifier.padding(start = AhaarlySpacing.s))
    }
    adding?.let { DrinkEditor(vm, LocalDate.parse(it), today, zone, settings, null) { adding = null } }
}

/** DH-44, DH-45: the Add drink sheet over a food chat; the drink's turn goes into that chat. */
@Composable
internal fun ChatDrinkSheet(
    vm: DashboardViewModel, chat: String, daily: LocalDate?, today: LocalDate, zone: ZoneId, settings: Settings?,
    close: () -> Unit,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.clearError() }
    DrinkEditor(vm, com.piyushdoorwar.ahaarly.core.time.ChatDay.foodDay(daily, today), today, zone, settings, null, chat = chat, daily = daily, close = close)
}

/** SK-68: the drink editor over a chat, opened by a correction; Save there is the review (DH-46). */
@Composable
internal fun ChatDrinkEditSheet(
    vm: DashboardViewModel, drink: DrinkEntry, change: DrinkChange, today: LocalDate, zone: ZoneId, settings: Settings?,
    saved: () -> Unit, close: () -> Unit,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.clearError() }
    DrinkEditor(vm, LocalDate.parse(change.date ?: drink.date), today, zone, settings, drink, change = change, saved = saved, close = close)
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
    val existingFood by androidx.compose.runtime.produceState(emptySet<String>(), shown.mapNotNull { it.foodEntryId }) {
        value = vm.existingFoodIds(shown.mapNotNull { it.foodEntryId })
    }
    var editing by com.piyushdoorwar.ahaarly.ui.components.rememberOpenRow<DrinkEntry>(date.toString())
    var deleting by remember(date) { mutableStateOf<DrinkEntry?>(null) }
    com.piyushdoorwar.ahaarly.ui.components.EndsWait(DRINKS_WAIT, date)
    var syncReview by remember(date) { mutableStateOf<List<DrinkEntry>?>(null) }

    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionHeader("Drinks", back)
        LazyColumn(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth().edgeBounce(), contentPadding = PaddingValues(AhaarlySpacing.l),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            item {
                DashboardCard(date.format(dashboardDate), AppIcons.drink, contentGap = AhaarlySpacing.s, headerActions = {
                    if (settings?.hydrationSync == true) RefreshActionIcon("Sync existing drinks", "Checking drinks to sync",
                        action.checkingExisting, enabled = !action.busy) { vm.loadExistingDrinks { syncReview = it } }
                    DrinkQuickAdd(vm, date, today, zone, settings, iconOnly = true)
                }) {
                    val noDrinks = shown.none { it.isLoggedDrink() } && external.isEmpty()
                    if (noDrinks) DashboardNote("No drinks logged. Tap + to add one.")
                    else {
                        // LK-94: an empty day shows only the UC-18 line.
                        val water = shown.filter { it.isLoggedDrink() && it.plainWater }.sumOf { it.volumeMl }
                        DashboardNote("${displayAmount(water, "mL")} mL plain water logged in Ahaarly")
                    }
                    action.status?.let { ActivityStatusLine(it, ActivityStatus.RUNNING) }
                    action.error?.let { Text(it, color = colors.warning) }
                }
            }
            items(shown, key = { it.id }) { row ->
                DrinkCard(row, linked = row.foodEntryId in existingFood, hydrationSync = settings?.hydrationSync == true, busy = action.busy,
                    onEdit = { vm.clearError(); editing = row }, onDelete = { deleting = row }, onRetry = { vm.retryDrink(row.id) })
            }
            items(external.sortedBy { it.time }) { record ->
                ExternalDrinkCard(record.source, displayAmount(record.volume, "mL"),
                    record.time.atZone(zone).toLocalTime().format(drinkClock))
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
        AskDialog(onDismissRequest = { deleting = null }, title = { Text("Delete drink?") },
            text = { Text("${row.label} · ${displayAmount(row.volumeMl, "mL")} mL · ${date.format(dashboardDate)} at ${row.loggedTime()}" +
                if (row.mayBeSynced) "\n\nThis removes the drink from the drink log and Health Connect." else "") },
            confirmButton = { TextButton(onClick = { vm.deleteDrink(row); deleting = null }) { Text("Delete", color = colors.danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
    syncReview?.let { rows ->
        FormSheet(ownScroll = true, onDismissRequest = { syncReview = null }, title = { Text("Sync existing drinks") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                if (rows.isEmpty()) Text("All eligible drinks are already synced.")
                rows.forEach {
                    val operation = if (it.status == DRINK_DELETING) "Remove" else "Save"
                    Text("$operation ${it.label} · ${displayAmount(it.volumeMl, "mL")} mL · ${runCatching { LocalDate.parse(it.date).format(dashboardDate) }.getOrDefault(it.date)} ${it.loggedTime()}")
                }
            } },
            confirmButton = { PrimaryButton(onClick = { vm.syncExisting(rows); syncReview = null }, enabled = rows.isNotEmpty()) { Text("Sync") } },
            dismissButton = { TextButton(onClick = { syncReview = null }) { Text("Cancel") } })
    }
}

/** DH-53: an amount as the field shows it, "250" or "187.5". */
internal fun plainMl(ml: Double): String = ml.toBigDecimal().stripTrailingZeros().toPlainString()

private fun DrinkEntry.loggedTime(): String =
    Instant.ofEpochMilli(consumedAt).atOffset(ZoneOffset.ofTotalSeconds(offsetSeconds)).toLocalTime().format(drinkClock)

@Composable
private fun DrinkEditor(
    vm: DashboardViewModel, sheetDate: LocalDate, today: LocalDate, zone: ZoneId, settings: Settings?,
    original: DrinkEntry?, chat: String? = null, daily: LocalDate? = null, change: DrinkChange? = null,
    saved: (() -> Unit)? = null, close: () -> Unit,
) {
    val action by vm.action.collectAsStateWithLifecycle()
    val id = rememberSaveable(original?.id) { original?.id ?: RecordIds.new() }
    // NC-19: the sheet keeps the day and the moment it was opened with.
    val date = LocalDate.parse(rememberSaveable(original?.id) { sheetDate.toString() })
    val opened = ZonedDateTime.parse(rememberSaveable(original?.id) { ZonedDateTime.now(zone).toString() })
    var attemptedSave by rememberSaveable(id) { mutableStateOf(false) }
    var type by rememberSaveable(original) { mutableStateOf(when {
        original == null || original.plainWater -> DrinkType.WATER
        else -> DrinkType.OTHER
    }) }
    var label by rememberSaveable(original) { mutableStateOf(original?.label.orEmpty()) }
    // DH-53: a new drink starts with my glass size (ST-20); settings can arrive after the sheet opens.
    val glass = plainMl(settings?.dashboard?.quickGlassMl ?: DashboardPreferences().quickGlassMl)
    var chosenAmount by rememberSaveable(original) { mutableStateOf((change?.volumeMl ?: original?.volumeMl)?.let(::plainMl)) }
    val amount = chosenAmount ?: glass
    var custom by rememberSaveable(original) { mutableStateOf(original != null && amount != glass) }
    var pickedDate by rememberSaveable(original) { mutableStateOf<String?>(null) }
    val drinkDate = pickedDate ?: date.toString()
    var time by rememberSaveable(original) { mutableStateOf(change?.time ?: original?.loggedTime().orEmpty()) }
    var choosingBottle by rememberSaveable { mutableStateOf(false) }
    var rememberBottle by rememberSaveable { mutableStateOf(false) }
    // Settings can arrive after the sheet opens, so only what I typed is kept.
    var typedBottle by rememberSaveable { mutableStateOf<String?>(null) }
    val bottle = typedBottle ?: settings?.dashboard?.bottleMl?.toBigDecimal()?.stripTrailingZeros()?.toPlainString().orEmpty()
    var half by rememberSaveable { mutableStateOf(false) }
    val displayName = when (type) {
        DrinkType.WATER -> "Water"
        DrinkType.COFFEE, DrinkType.OTHER -> label.trim().ifBlank { type.label }
    }
    // DH-52, UC-31: a decimal comma reads as in every other amount field.
    val parsedBottle = NumberText.read(bottle)
    val volume = if (choosingBottle) parsedBottle?.let { if (half) it / 2 else it } else NumberText.read(amount)
    val parsedDate = runCatching { LocalDate.parse(drinkDate.trim()) }.getOrNull()
    // The field holds a picked "14:00" or the logged time as the phone writes it, "2:00 pm".
    val parsedTime = runCatching { LocalTime.parse(time.trim()) }
        .recoverCatching { LocalTime.parse(time.trim(), drinkClock) }.getOrNull()
    val now = Instant.now()
    val consumed = when {
        original != null && time == original.loggedTime() && parsedDate?.toString() == original.date ->
            Instant.ofEpochMilli(original.consumedAt).atOffset(ZoneOffset.ofTotalSeconds(original.offsetSeconds))
        time.isNotBlank() && parsedTime == null -> null
        else -> drinkMoment(parsedDate, parsedTime, opened, now.atZone(zone))?.toOffsetDateTime()
    }
    val issue = drinkEditorIssue(choosingBottle, parsedBottle, volume, parsedDate, consumed, now)
    val valid = issue == null
    FormSheet(
        ownScroll = true, onDismissRequest = { if (!action.busy) close() },
        title = { Text(if (original == null) "Add drink" else "Edit drink") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    DrinkType.entries.forEach { option ->
                        AhaarlyFilterChip(type == option, { type = option; label = "" }, { ChipLabel(option.label) }, enabled = !action.busy)
                    }
                }
                if (type != DrinkType.WATER) {
                    LimitedTextField(label, { label = it }, limit = TextLimit.SHORT_NAME, singleLine = true, label = { Text("Drink name") }, enabled = !action.busy)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    val glassChosen = !choosingBottle && !custom && amount == glass
                    AhaarlyFilterChip(glassChosen, { choosingBottle = false; custom = false; chosenAmount = null },
                        { ChipLabel("$glass mL") }, enabled = !action.busy)
                    AhaarlyFilterChip(choosingBottle, {
                        choosingBottle = true
                        if (settings?.dashboard?.bottleMl == null) rememberBottle = true
                    }, { ChipLabel("My bottle") }, enabled = !action.busy)
                    AhaarlyFilterChip(!choosingBottle && !glassChosen, { choosingBottle = false; custom = true }, { ChipLabel("Custom amount") }, enabled = !action.busy)
                }
                if (choosingBottle) {
                    com.piyushdoorwar.ahaarly.ui.components.NumberField(bottle, { typedBottle = it; rememberBottle = true }, "Bottle capacity in mL",
                        Modifier.fillMaxWidth(), unit = "mL", enabled = !action.busy,
                        isError = bottle.isNotBlank() && issue == DrinkEditorIssue.BOTTLE)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        AhaarlyFilterChip(!half, { half = false }, { ChipLabel("Full bottle") }, enabled = !action.busy)
                        AhaarlyFilterChip(half, { half = true }, { ChipLabel("Half bottle") }, enabled = !action.busy)
                    }
                } else {
                    com.piyushdoorwar.ahaarly.ui.components.NumberField(amount, { chosenAmount = it }, "Amount drunk in mL", Modifier.fillMaxWidth(),
                        unit = "mL", enabled = !action.busy, isError = amount.isNotBlank() && issue == DrinkEditorIssue.AMOUNT)
                }
                // LK-99: the day and time are picked; an empty time means now.
                if ((original != null || date != today) && change?.volumeOnly != true) com.piyushdoorwar.ahaarly.ui.components.PickedDateField("Food day", drinkDate, { pickedDate = it },
                    max = today, enabled = !action.busy, isError = parsedDate == null || parsedDate > today)
                if (change?.volumeOnly != true) com.piyushdoorwar.ahaarly.ui.components.PickedTimeField("Time", time, { time = it },
                    enabled = !action.busy, isError = time.isNotBlank() && (consumed == null || consumed.toInstant().isAfter(now)),
                    emptyText = when (parsedDate) {
                        today -> "Now"
                        opened.toLocalDate() -> opened.format(drinkClock)
                        else -> "Not set"
                    })
                change?.let { Text("Was: ${it.was}", color = LocalAhaarlyColors.current.muted) }
                if (original?.foodEntryId != null && valid &&
                    (parsedDate?.toString() != original.date || original.consumedAt != requireNotNull(consumed).toInstant().toEpochMilli())
                ) Text("This also updates the linked Food log entry's date and time.")
                if (attemptedSave && !action.busy) action.error?.let { Text(it, color = LocalAhaarlyColors.current.warning) }
                com.piyushdoorwar.ahaarly.ui.components.ReasonLine(
                    com.piyushdoorwar.ahaarly.core.nutrition.UnlikelyNumbers.drink(volume), color = LocalAhaarlyColors.current.warning) // CF-18
                com.piyushdoorwar.ahaarly.ui.components.ReasonLine(issue?.message?.takeUnless { action.busy })
            }
        },
        confirmButton = {
            PrimaryButton(enabled = valid && !action.busy,
                modifier = Modifier.semantics { issue?.let { stateDescription = it.message } }, onClick = {
                val at = requireNotNull(consumed)
                val day = if (time.isBlank()) at.toLocalDate() else requireNotNull(parsedDate)
                val row = DrinkEntry(id, day.toString(), at.toInstant().toEpochMilli(), at.offset.totalSeconds,
                    displayName, type == DrinkType.WATER, requireNotNull(volume), original?.foodEntryId,
                    original?.proposalMessageId, syncVersion = original?.syncVersion ?: 1)
                attemptedSave = true
                val turn = if (original != null) null else DrinkTurnTarget(chat, daily,
                    DrinkTurn.chosenTime(parsedTime, requireNotNull(parsedDate), today, now.atZone(zone).toLocalTime(),
                        opened.toLocalTime()))
                vm.saveDrink(row, parsedBottle.takeIf { choosingBottle && rememberBottle }, turn, saved ?: close)
            }) { Text(if (attemptedSave && action.savingLocally) "Saving…" else "Save") }
        },
        dismissButton = { TextButton(onClick = close, enabled = !action.busy) { Text("Cancel") } },
    )
}

/** DH-42: what a drink card shows about Health Connect; settled sync is only a glyph. */
internal sealed interface DrinkSyncDisplay {
    data object None : DrinkSyncDisplay
    data object Synced : DrinkSyncDisplay
    data class Line(val text: String, val status: ActivityStatus, val retry: Boolean) : DrinkSyncDisplay
}

internal fun drinkSyncDisplay(row: DrinkEntry, hydrationSync: Boolean): DrinkSyncDisplay = when (row.status) {
    DRINK_SYNCED -> DrinkSyncDisplay.Synced
    DRINK_PENDING, DRINK_DELETING -> {
        val error = row.syncError
        DrinkSyncDisplay.Line(error ?: if (hydrationSync) "Health Connect update pending" else "Health Connect update paused",
            if (error == null) ActivityStatus.WAITING else ActivityStatus.FAILED, retry = hydrationSync)
    }
    else -> DrinkSyncDisplay.None
}

/** DH-40..42: the TalkBack text of the card body, in reading order; edit, delete and Retry stay separate stops. */
internal fun drinkCardDescription(row: DrinkEntry, sync: DrinkSyncDisplay, linked: Boolean = row.foodEntryId != null): String = buildList {
    add(row.label)
    add(displayAmount(row.volumeMl, "mL").let { "$it millilitres" })
    add(row.loggedTime())
    add("Ahaarly")
    if (linked) add("linked to Food log")
    when (sync) {
        DrinkSyncDisplay.Synced -> add("synced to Health Connect")
        is DrinkSyncDisplay.Line -> add(sync.text)
        DrinkSyncDisplay.None -> Unit
    }
}.joinToString(", ")

/** DH-41, DH-42: a plain label, not a control: no tap, no target, not its own TalkBack stop. */
@Composable
private fun DrinkChip(text: String, icon: Int? = null) {
    val colors = LocalAhaarlyColors.current
    Row(Modifier.clearAndSetSemantics { }.border(1.dp, colors.border, androidx.compose.foundation.shape.RoundedCornerShape(AhaarlySpacing.s))
        .padding(horizontal = AhaarlySpacing.s, vertical = AhaarlySpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(14.dp), tint = colors.muted)
        Text(text, color = colors.muted, style = MaterialTheme.typography.labelSmall)
    }
}

/** DH-40: surface, 1dp border, large radius; padding m by l. */
@Composable
private fun DrinkCardFrame(content: @Composable () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val shape = MaterialTheme.shapes.large
    Column(Modifier.fillMaxWidth().background(colors.surface, shape).border(1.dp, colors.border, shape)
        .padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.m)) { content() }
}

/** DH-40: row 1 name and time; at large text the time drops under the name rather than being cut. */
@Composable
private fun DrinkTitleRow(title: String, time: String, description: String, trailingGlyph: Boolean) {
    val colors = LocalAhaarlyColors.current
    val large = LocalDensity.current.fontScale >= 1.3f
    val timeText: @Composable () -> Unit = {
        Text(time, color = colors.muted, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 24.dp).semantics(mergeDescendants = true) { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(AppIcons.drink), null, Modifier.size(20.dp), tint = colors.accent)
        if (large) Column(Modifier.weight(1f)) {
            Text(title, color = colors.ink, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            timeText()
        } else {
            Text(title, Modifier.weight(1f), color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall)
            if (trailingGlyph) Icon(painterResource(AppIcons.statusDone), null, Modifier.size(16.dp), tint = colors.muted)
            timeText()
        }
        if (large && trailingGlyph) Icon(painterResource(AppIcons.statusDone), null, Modifier.size(16.dp), tint = colors.muted)
    }
}

@Composable
internal fun DrinkCard(
    row: DrinkEntry, linked: Boolean, hydrationSync: Boolean, busy: Boolean, onEdit: () -> Unit, onDelete: () -> Unit, onRetry: () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    val sync = drinkSyncDisplay(row, hydrationSync)
    val logged = row.isLoggedDrink()
    DrinkCardFrame {
        DrinkTitleRow(row.label, row.loggedTime(), drinkCardDescription(row, sync, linked), trailingGlyph = sync == DrinkSyncDisplay.Synced)
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
                Text("${displayAmount(row.volumeMl, "mL")} mL", color = colors.ink,
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
            }
            if (logged) Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                TooltipIconButton(AppIcons.edit, "Edit ${row.label}", tint = colors.ink, enabled = !busy, glyphSize = 20.dp, onClick = onEdit)
                TooltipIconButton(AppIcons.delete, "Delete ${row.label}", tint = colors.danger, enabled = !busy, glyphSize = 20.dp, onClick = onDelete)
            }
        }
        val line = sync as? DrinkSyncDisplay.Line
        if (linked || line != null) FlowRow(Modifier.padding(top = AhaarlySpacing.s),
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically) {
            if (linked) DrinkChip("Food log", AppIcons.link)
            if (line != null) {
                Box(Modifier.clearAndSetSemantics { }) { ActivityStatusLine(line.text, line.status, style = MaterialTheme.typography.labelMedium) }
                if (line.retry && logged) TextButton(enabled = !busy, onClick = onRetry,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text("Retry sync") }
            }
        }
    }
}

/** DH-42: a Health Connect card has the same shape; the volume only, a chip, no edit, delete or sync status. */
@Composable
private fun ExternalDrinkCard(source: String, volume: String, time: String) {
    val colors = LocalAhaarlyColors.current
    DrinkCardFrame {
        DrinkTitleRow(source, time, "$source, $volume millilitres, $time, from Health Connect", trailingGlyph = false)
        Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$volume mL", Modifier.clearAndSetSemantics { }, color = colors.ink,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
        }
        Row(Modifier.padding(top = AhaarlySpacing.s)) { DrinkChip("From Health Connect") }
    }
}
