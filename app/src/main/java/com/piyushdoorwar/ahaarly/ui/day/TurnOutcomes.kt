package com.piyushdoorwar.ahaarly.ui.day

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.components.listRowTextInset
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.format.Numbers
import com.piyushdoorwar.ahaarly.core.dashboard.DrinkTurn
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.data.db.DRINK_DELETING
import com.piyushdoorwar.ahaarly.data.db.DRINK_PENDING
import com.piyushdoorwar.ahaarly.data.db.DRINK_SYNCED
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.editOriginal
import com.piyushdoorwar.ahaarly.data.db.foodItem
import com.piyushdoorwar.ahaarly.data.db.isLoggedDrink
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatusLine
import com.piyushdoorwar.ahaarly.ui.components.SaveFeedbackEvent
import com.piyushdoorwar.ahaarly.ui.components.SaveFeedback
import com.piyushdoorwar.ahaarly.ui.components.SaveTick
import com.piyushdoorwar.ahaarly.ui.components.icon
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

internal data class LoggedOutcomeItem(val food: FoodEntry, val fluid: DrinkEntry?)
internal data class LoggedOutcomeGroup(val meal: MealType, val edited: Boolean, val items: List<LoggedOutcomeItem>)
/** OC-08: a drink row is Added, Updated (saved again after a first save) or Removed. */
internal enum class DrinkOutcomeKind(val title: String) {
    ADDED("Added to hydration"), UPDATED("Updated drink"), REMOVED("Removed from hydration")
}

internal fun DrinkEntry.outcomeKind() = when {
    status == DRINK_DELETING -> DrinkOutcomeKind.REMOVED
    syncVersion > 1 -> DrinkOutcomeKind.UPDATED
    else -> DrinkOutcomeKind.ADDED
}

/** OC-09: [other] are names of saved items of a kind this builder does not recognise; they get a generic row. */
internal data class LoggedOutcomes(val foods: List<LoggedOutcomeGroup>, val drinks: List<DrinkEntry>,
    val other: List<String> = emptyList())

// OC-01..03, OC-08, OC-09: a drink folded under a food saved or edited in the same turn is already
// represented by that food's receipt; every other logged drink, including one linked to an earlier
// turn's food, is its own row so that no saved turn renders blank.
internal fun loggedOutcomes(
    saved: List<FoodEntry>, edits: List<FoodEntry>, drinks: List<DrinkEntry>, linked: List<DrinkEntry>,
    other: List<String> = emptyList(),
): LoggedOutcomes {
    // OC-03: a food saved in this turn folds only a drink stored in this turn; an edited food keeps its linked drink.
    val turnFluids = drinks.filter(DrinkEntry::isLoggedDrink).associateBy { it.foodEntryId }
    val editFluids = (linked + drinks).filter(DrinkEntry::isLoggedDrink).associateBy { it.foodEntryId }
    val foods = listOf(false to saved, true to edits).flatMap { (edited, entries) ->
        val fluids = if (edited) editFluids else turnFluids
        entries.groupBy { MealType.fromKey(it.meal_type) }.map { (meal, group) ->
            LoggedOutcomeGroup(meal, edited, group.map { row ->
                LoggedOutcomeItem(row, fluids[row.editOriginal()?.id ?: row.id])
            })
        }
    }
    val folded = foods.flatMap { it.items }.mapNotNull { it.fluid?.id }.toSet()
    return LoggedOutcomes(foods, drinks.filter { (it.isLoggedDrink() || it.status == DRINK_DELETING) && it.id !in folded }, other)
}

/**
 * DH-46, DH-48: the drink rows of a drink turn. A drink that no longer exists shows as removed, from
 * what the turn recorded. An edit is "Updated drink", also after a restore that resets the version.
 */
internal fun drinkTurnRows(message: ChatMessage, rows: List<DrinkEntry>): List<DrinkEntry> {
    val snapshot = DrinkTurn.snapshot(message.api_content)
    val current = rows.filter { it.isLoggedDrink() || it.status == DRINK_DELETING }.map { row ->
        val changed = snapshot != null && (row.label != snapshot.label || row.volumeMl != snapshot.volumeMl ||
            row.date != snapshot.date)
        if (changed && row.syncVersion == 1L) row.copy(syncVersion = 2) else row
    }
    if (current.isNotEmpty() || snapshot == null) return current
    return listOf(DrinkEntry("removed:${message.id}", snapshot.date, message.created_at, 0, snapshot.label, false,
        snapshot.volumeMl, proposalMessageId = message.id, status = DRINK_DELETING))
}

/** OC-08: the muted second line for a drink linked to a food entry from an earlier turn. */
internal fun linkedFoodLine(drink: DrinkEntry, food: FoodEntry?): String? {
    food ?: return null
    val meal = MealType.fromKey(food.meal_type).label
    val whenText = if (food.date == drink.date) java.time.Instant.ofEpochMilli(food.eaten_at)
        .atOffset(java.time.ZoneOffset.ofTotalSeconds(food.eaten_at_offset))
        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")) else food.date
    return "Linked to Food log: ${food.name}, $meal, $whenText"
}

/** OC-08: what TalkBack reads for the row. */
internal fun hydrationOutcomeDescription(drink: DrinkEntry, food: FoodEntry?,
    kind: DrinkOutcomeKind = DrinkOutcomeKind.ADDED): String =
    "${kind.title}, ${drink.label}, ${Numbers.withUnit(drink.volumeMl, "mL").replace("mL", "millilitres")}" +
        (food?.let { ", linked to Food log entry ${it.name}" } ?: "")

private data class ReceiptSync(val status: ActivityStatus, val reason: String?, val foodId: String? = null, val drinkId: String? = null)

private fun FoodEntry.receiptSync(): ReceiptSync? = when (status) {
    "sync_failed" -> ReceiptSync(ActivityStatus.FAILED, sync_error, foodId = id)
    "confirmed" -> ReceiptSync(ActivityStatus.RUNNING, null, foodId = id)
    "synced" -> ReceiptSync(ActivityStatus.DONE, null)
    else -> null
}

private fun DrinkEntry.receiptSync(): ReceiptSync? = when (status) {
    DRINK_PENDING -> ReceiptSync(if (syncError == null) ActivityStatus.RUNNING else ActivityStatus.FAILED,
        syncError, drinkId = id)
    DRINK_SYNCED -> ReceiptSync(ActivityStatus.DONE, null)
    else -> null
}

@Composable
internal fun TurnOutcomes(
    outcomes: LoggedOutcomes, currentFoods: Map<String, FoodEntry>, actionCount: Int,
    foodById: (String) -> FoodEntry? = { null },
    busy: Boolean, retry: (List<String>, List<String>) -> Unit, allowNutrition: () -> Unit,
    saveFeedback: SaveFeedbackEvent? = null,
    photo: java.io.File? = null,
    /** DH-46: set for a drink turn, so a drink on another food day shows its date. */
    chatDay: java.time.LocalDate? = null,
    actionRow: @Composable (Int) -> Unit,
) {
    val (foods, drinks, other) = outcomes
    if (foods.isEmpty() && drinks.isEmpty() && other.isEmpty() && actionCount == 0) return
    val colors = LocalAhaarlyColors.current
    val foodSyncs = foods.map { group ->
        group.items.flatMap { item ->
            val food = if (group.edited) item.food.editOriginal()?.id?.let(currentFoods::get) else item.food
            listOfNotNull(food?.receiptSync(), item.fluid?.receiptSync())
        }
    }
    val drinkSyncs = drinks.map { listOfNotNull(it.receiptSync()) }
    val syncs = (foodSyncs + drinkSyncs).flatten().distinct()
    val hasMixedResult = syncs.any { it.status == ActivityStatus.FAILED } && syncs.any { it.status != ActivityStatus.FAILED }

    Surface(Modifier.fillMaxWidth(), color = colors.surface, shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, colors.border)) {
        Column(Modifier.padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            foods.forEachIndexed { index, group ->
                if (index > 0) ReceiptDivider()
                val title = if (group.edited) "Updated ${group.meal.label}" else "Logged to ${group.meal.label}"
                OutcomeRow(if (group.edited) AppIcons.edit else group.meal.icon(), title,
                    Numbers.withUnit(group.items.sumOf { it.food.kcal }, "kcal"), savedLocally = true,
                    saveFeedback = saveFeedback.takeIf { index == 0 }, photo = photo.takeIf { index == 0 && !group.edited }) {
                    group.items.forEach { (item, fluid) ->
                        OutcomeItem("${item.foodItem().recordName} · ${Numbers.withUnit(item.quantity, item.unit)}",
                            if (group.items.size > 1) Numbers.withUnit(item.kcal, "kcal") else null)
                        if (fluid != null) Text("${Numbers.withUnit(fluid.volumeMl, "mL")} counted as fluid",
                            color = colors.muted, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                    }
                }
                if (hasMixedResult) ReceiptStatus(foodSyncs[index].filter { it.status == ActivityStatus.FAILED },
                    busy, retry, allowNutrition, modifier = Modifier.padding(start = AhaarlySpacing.xxl))
            }
            drinks.forEachIndexed { index, drink ->
                if (foods.isNotEmpty() || index > 0) ReceiptDivider()
                val linkedFood = drink.foodEntryId?.let(foodById)
                val kind = drink.outcomeKind()
                val otherDay = chatDay?.let { DrinkTurn.otherDay(drink.date, it) }
                OutcomeRow(AppIcons.drink, kind.title, savedLocally = true,
                    description = hydrationOutcomeDescription(drink, linkedFood, kind) + otherDay?.let { ", $it" }.orEmpty(),
                    saveFeedback = saveFeedback.takeIf { foods.isEmpty() && index == 0 }) {
                    OutcomeItem("${drink.label} · ${Numbers.withUnit(drink.volumeMl, "mL")}" + otherDay?.let { " · $it" }.orEmpty())
                    (if (kind == DrinkOutcomeKind.REMOVED) linkedFood?.let { "The Food log entry stays" } else linkedFoodLine(drink, linkedFood))?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.labelMedium) }
                }
                if (hasMixedResult) ReceiptStatus(drinkSyncs[index].filter { it.status == ActivityStatus.FAILED },
                    busy, retry, allowNutrition, modifier = Modifier.padding(start = AhaarlySpacing.xxl))
            }
            other.forEachIndexed { index, name ->
                if (foods.isNotEmpty() || drinks.isNotEmpty() || index > 0) ReceiptDivider()
                OutcomeRow(AppIcons.check, "Saved", savedLocally = true) { OutcomeItem(name) }
            }
            repeat(actionCount) { index ->
                if (foods.isNotEmpty() || drinks.isNotEmpty() || other.isNotEmpty() || index > 0) ReceiptDivider()
                actionRow(index)
            }
            val foot = if (hasMixedResult) syncs.filter { it.status != ActivityStatus.FAILED } else syncs
            if (foot.isNotEmpty()) {
                HorizontalDivider(color = colors.border)
                ReceiptStatus(foot, busy, retry, allowNutrition)
            }
        }
    }
}

/** LK-73, IC-01: the saved-food bookmark is filled once the save has committed. */
internal fun savedGlyph(@DrawableRes icon: Int, savedLocally: Boolean): Int =
    if (savedLocally && icon == AppIcons.savedFood) AppIcons.savedFoodDone else icon

@Composable
internal fun OutcomeRow(
    @DrawableRes icon: Int, title: String, amount: String? = null, completed: Boolean = false,
    savedLocally: Boolean = false, saveFeedback: SaveFeedbackEvent? = null,
    photo: java.io.File? = null,
    description: String? = null,
    content: @Composable () -> Unit,
) {
    val colors = LocalAhaarlyColors.current
    SaveFeedback(saveFeedback) { progress, motion ->
    Row(Modifier.fillMaxWidth().then(motion).semantics(mergeDescendants = true) {
        if (description != null) contentDescription = description
    }, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        // LK-60: the collapsed summary row shows the same meal photo at 32dp; LK-56 ink glyph otherwise.
        if (photo != null) com.piyushdoorwar.ahaarly.ui.components.MealPhotoThumbnail(photo, 32.dp)
        // LK-73: a food saved to My Foods turns the outlined bookmark into the filled one (150ms).
        else androidx.compose.animation.Crossfade(savedGlyph(icon, savedLocally),
            animationSpec = if (com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled())
                com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.inPlace(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SMALL)
            else com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.instant(), label = "Saved glyph") { glyph ->
            Icon(painterResource(glyph), null, Modifier.padding(top = 1.dp).size(20.dp), tint = colors.ink)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Text(title, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleSmall, color = colors.ink)
                if (amount != null) Text(amount, Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = colors.ink)
                if (savedLocally) SaveTick(progress, colors.accent)
                else if (completed) Icon(painterResource(AppIcons.statusDone), null, Modifier.size(16.dp), tint = colors.muted)
            }
            content()
        }
    }
    }
}

@Composable
internal fun OutcomeItem(text: String, amount: String? = null) {
    val colors = LocalAhaarlyColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.Top) {
        Text(text, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.body,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
        if (amount != null) Text(amount, color = colors.muted,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun ReceiptDivider() {
    HorizontalDivider(Modifier.padding(start = listRowTextInset(20.dp, AhaarlySpacing.m)), color = LocalAhaarlyColors.current.border)
}

@Composable
private fun ReceiptStatus(
    syncs: List<ReceiptSync>, busy: Boolean, retry: (List<String>, List<String>) -> Unit,
    allowNutrition: () -> Unit, modifier: Modifier = Modifier,
) {
    if (syncs.isEmpty()) return
    val failures = syncs.filter { it.status == ActivityStatus.FAILED }
    val status = when {
        failures.isNotEmpty() -> ActivityStatus.FAILED
        syncs.any { it.status == ActivityStatus.RUNNING } -> ActivityStatus.RUNNING
        else -> ActivityStatus.DONE
    }
    val reasons = failures.mapNotNull { it.reason }.distinct()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
        ActivityStatusLine(when (status) {
            ActivityStatus.FAILED -> (listOf("Not in Health Connect") + reasons).joinToString(" · ")
            ActivityStatus.RUNNING -> "Syncing with Health Connect…"
            else -> "In Health Connect"
        }, status)
        if (failures.isNotEmpty()) {
            Row {
                TextButton(enabled = !busy, onClick = { retry(failures.mapNotNull { it.foodId }, failures.mapNotNull { it.drinkId }) }) {
                    Text("Retry")
                }
                if ("Health Connect permission not granted" in reasons) {
                    TextButton(enabled = !busy, onClick = allowNutrition) { Text("Allow Health Connect") }
                }
            }
        }
    }
}
