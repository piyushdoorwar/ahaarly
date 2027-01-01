package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.core.nutrition.RepeatLog
import com.piyushdoorwar.ahaarly.core.nutrition.UnlikelyNumbers
import com.piyushdoorwar.ahaarly.ui.components.rememberTypedValues
import androidx.compose.runtime.saveable.rememberSaveable
import com.piyushdoorwar.ahaarly.ui.components.LimitedTextField
import com.piyushdoorwar.ahaarly.core.text.TextLimit
import com.piyushdoorwar.ahaarly.core.lookup.sourceBadge
import com.piyushdoorwar.ahaarly.core.allergen.AllergenCheck
import com.piyushdoorwar.ahaarly.core.allergen.AllergenFood
import com.piyushdoorwar.ahaarly.core.allergen.allergenFood
import com.piyushdoorwar.ahaarly.ui.components.pressFeel
import com.piyushdoorwar.ahaarly.core.plan.PlanEdit
import com.piyushdoorwar.ahaarly.core.chat.ChosenAmount
import com.piyushdoorwar.ahaarly.core.chat.LoggedAmount
import com.piyushdoorwar.ahaarly.core.model.SavedServingIssue
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.AhaarlyFilterChip
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel
import com.piyushdoorwar.ahaarly.ui.components.AllergenDishNote
import com.piyushdoorwar.ahaarly.ui.components.AllergenLines
import com.piyushdoorwar.ahaarly.ui.components.AllergenSummary
import com.piyushdoorwar.ahaarly.ui.components.LocalFoodPreferences
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.piyushdoorwar.ahaarly.ui.components.listRowTextInset
import com.piyushdoorwar.ahaarly.ui.components.BetweenRowsDivider
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.IconTile
import com.piyushdoorwar.ahaarly.ui.components.growOpen
import com.piyushdoorwar.ahaarly.ui.components.countUp
import com.piyushdoorwar.ahaarly.ui.components.staggerIn
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import com.piyushdoorwar.ahaarly.ui.components.MealPhotoThumbnail
import com.piyushdoorwar.ahaarly.ui.components.StatusBadge
import com.piyushdoorwar.ahaarly.core.format.Numbers
import com.piyushdoorwar.ahaarly.core.look.CardMealLine
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.NutritionRules
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.PROPOSAL_SUPERSEDED
import com.piyushdoorwar.ahaarly.data.db.PROPOSAL_TARGET_CHANGED
import com.piyushdoorwar.ahaarly.data.db.editOriginal
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.needsEstimateNotice
import com.piyushdoorwar.ahaarly.data.db.foodItem
import com.piyushdoorwar.ahaarly.data.db.summary
import com.piyushdoorwar.ahaarly.data.db.withItem
import com.piyushdoorwar.ahaarly.health.NutritionRecordMapper
import com.piyushdoorwar.ahaarly.ui.components.FoodSourceIcon
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.icon
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private fun d(value: Double, unit: String?): String =
    if (value.isFinite()) displayAmount(value, unit) else "Out of range"

private val drinkDayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** Spec 14: a proposed drink shows its date only when it is not the chat's food day. */
internal fun drinkDetail(row: DrinkEntry, foodDay: LocalDate?): String {
    val amount = "${d(row.volumeMl, "mL")} mL"
    val date = runCatching { LocalDate.parse(row.date) }.getOrNull()
    return if (date == null || foodDay == null || date == foodDay) amount else "$amount · ${date.format(drinkDayFormat)}"
}

/** TS-06: what TalkBack offers on the totals strip. */
internal fun openDayLogLabel(day: LocalDate): String = "Open food log for ${day.format(drinkDayFormat)}"

/** TS-06: with [day] and [onOpen] the strip opens that day's log. */
@Composable
fun DayTotals(rows: List<FoodEntry>, modifier: Modifier = Modifier, day: LocalDate? = null, onOpen: (() -> Unit)? = null) {
    val colors = LocalAhaarlyColors.current
    val interaction = remember { MutableInteractionSource() }
    val opens = if (day == null || onOpen == null) Modifier else Modifier.pressFeel(interaction)
        .clickable(interactionSource = interaction, indication = LocalIndication.current,
            onClickLabel = openDayLogLabel(day), role = Role.Button, onClick = onOpen)
    val summary = remember(rows) { dayNutritionSummary(rows) }
    val amounts = summary.grams
    // TS-05: protein green, carbs blue, fat orange.
    val series = listOf(colors.series3, colors.series1, colors.series2)
    val shares = summary.macroShares
    Column(modifier.fillMaxWidth().background(colors.background)) {
        Column(opens.padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            // NV-09, TS-03, TS-05: four top-aligned columns that always span the width; the row scrolls
            // sideways only when the figures do not fit, whatever the text scale.
            val valueStyle = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val viewport = constraints.maxWidth
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    Layout(content = {
                        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.Top) {
                            val kcal = Numbers.text(summary.kcal, "kcal")
                            // LK-68: after a save the figures count up from the old totals to the new ones.
                            val shownKcal = Numbers.text(countUp(summary.kcal), "kcal")
                            Column(
                                Modifier.weight(1.4f).clearAndSetSemantics { contentDescription = "Calories $kcal kcal" },
                                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs),
                            ) {
                                Text("Calories", color = colors.muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                // LK-55: the calorie figure leads the strip in titleMedium. TS-05: no target here.
                                Text(shownKcal, color = colors.ink, maxLines = 1, softWrap = false,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
                            }
                            // TS-05: protein, carbs and fat are always equal-width columns.
                            listOf("Protein", "Carbs", "Fat").forEachIndexed { index, label ->
                                val value = Numbers.withUnit(amounts[index], "g")
                                val shownValue = Numbers.withUnit(countUp(amounts[index]), "g")
                                Column(
                                    Modifier.weight(1f).clearAndSetSemantics {
                                        contentDescription = "$label ${value.removeSuffix(" g")} grams"
                                    },
                                    verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs),
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(8.dp).background(series[index], CircleShape))
                                        Text(label, color = colors.muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                    }
                                    Text(shownValue, color = colors.ink, maxLines = 1, softWrap = false, style = valueStyle)
                                }
                            }
                        }
                    }) { measurables, incoming ->
                        // Fit: exactly the viewport. Overflow: the natural width, so the scroll row moves.
                        val row = measurables.single()
                        val width = maxOf(viewport, row.maxIntrinsicWidth(incoming.maxHeight.coerceAtMost(10_000)))
                        val placeable = row.measure(Constraints.fixedWidth(width))
                        layout(width, placeable.height) { placeable.place(0, 0) }
                    }
                }
            }
            // LK-68: the macro bar segments grow to their new widths with the figures.
            val grownShares = shares.map { countUp(it) }
            val present = shares.indices.filter { shares[it] > 0 }
            Row(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
                .then(if (present.isEmpty()) Modifier.background(colors.border) else Modifier)
                .clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
                present.forEach { index ->
                    val share = grownShares[index].toFloat().coerceAtLeast(Float.MIN_VALUE)
                    Box(Modifier.weight(share).height(4.dp).background(series[index]))
                }
            }
        }
        HorizontalDivider(color = colors.border)
    }
}

@Composable
fun ProposalCard(
    rows: List<FoodEntry>, enabled: Boolean, onEdit: (FoodEntry) -> Unit,
    onReview: () -> Unit, onDiscard: () -> Unit,
    drinks: List<DrinkEntry> = emptyList(), onEditDrink: (DrinkEntry) -> Unit = {},
    resolution: String? = null,
    onSaveFood: ((FoodEntry) -> Unit)? = null,
    readWithoutAi: Boolean = false,
    copiedLocally: Boolean = false,
    barcodeNudge: (@Composable (FoodEntry, Boolean) -> Unit)? = null,
    packagedLine: (@Composable (FoodEntry, Boolean) -> Boolean)? = null,
    // DX-20: a packaged row says below it what saving will do, and a saved food shows the filled bookmark.
    isPackaged: (FoodEntry) -> Boolean = { false },
    isSaved: (FoodEntry) -> Boolean = { it.source == "my_food" || it.my_food_id != null },
    foodDay: LocalDate? = null,
    photo: java.io.File? = null,
    entering: Boolean = false,
    fluid: FluidControls? = null,
    onChangeMeal: ((List<FoodEntry>, MealType) -> Unit)? = null,
    /** CF-17: what is logged on the rows' food days, to point out a second log. */
    logged: List<FoodEntry> = emptyList(),
    /** CF-20: set for a Select food card, which is its own review. */
    chosen: ChosenCardControls? = null,
) {
    val colors = LocalAhaarlyColors.current
    var choosingMeal by remember { mutableStateOf(false) }
    // LK-68: a new card grows open from the status line, and its first five rows fade in 30ms apart.
    Surface(
        modifier = Modifier.fillMaxWidth().growOpen(entering), color = colors.surface,
        border = BorderStroke(1.dp, colors.border), shape = MaterialTheme.shapes.large,
    ) {
        Column {
            val originals = remember(rows) { rows.associate { it.id to it.editOriginal() } }
            val editCount = originals.values.count { it != null }
            val additions = rows.size - editCount + drinks.size
            val title = when {
                editCount > 0 && additions > 0 -> "Editing $editCount ${if (editCount == 1) "entry" else "entries"}, adding $additions"
                editCount == 1 -> "Editing 1 logged entry"
                editCount > 1 -> "Editing $editCount logged entries"
                rows.isEmpty() -> "Drinks to review"
                copiedLocally -> "Copied entries to review"
                drinks.isEmpty() -> if (readWithoutAi) "Food to review" else "Nutrition estimate"
                else -> "Food and drinks to review"
            }
            val icon = when {
                editCount > 0 -> AppIcons.edit
                rows.isEmpty() -> AppIcons.drink
                else -> rows.map { it.foodItem().mealType }.distinct().singleOrNull()?.icon() ?: AppIcons.mealUnknown
            }
            ProposalTableHeader(title, rows.size + drinks.size, icon, photo)
            // CF-15: one meal for every new row; edit rows keep theirs.
            val added = rows.filter { originals[it.id] == null }
            val addedMeals = added.map { it.foodItem().mealType }
            // CF-15: one new row carries its meal on its own line; the card control is for several.
            val mealControl = onChangeMeal != null && resolution == null && added.size > 1
            if (onChangeMeal != null && mealControl) {
                val common = addedMeals.distinct().singleOrNull()
                val label = common?.let { "Meal: ${it.label}" } ?: "Several meals"
                Row(Modifier.padding(horizontal = AhaarlySpacing.xs).heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                    .clickable(enabled = enabled, role = Role.Button, onClickLabel = "Change for all items") { choosingMeal = true }
                    .semantics(mergeDescendants = true) { contentDescription = "${if (common == null) "Meal: " else ""}$label. Change for all items" }
                    .padding(horizontal = AhaarlySpacing.s),
                    horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(common?.icon() ?: AppIcons.mealUnknown), null, Modifier.size(20.dp), tint = colors.muted)
                    Text(label, style = MaterialTheme.typography.labelLarge, color = colors.ink)
                    Icon(painterResource(AppIcons.next), null, Modifier.size(17.dp), tint = colors.muted)
                }
                if (choosingMeal) ActionSheet(onDismiss = { choosingMeal = false }, title = "Meal for all items") {
                    MealType.choices.forEach { type ->
                        ActionSheetRow(type.label, icon = type.icon()) {
                            choosingMeal = false
                            onChangeMeal(added, type)
                        }
                    }
                }
                // LK-113: lines, not boxes, separate the meal control, the items and the total.
                HorizontalDivider(color = colors.border)
            }
            // MP-73: the line above a Select food card already says "From My Foods".
            if (readWithoutAi && chosen == null) Text("Read without AI", Modifier.padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.s),
                color = colors.muted, style = MaterialTheme.typography.bodySmall)
            // CF-24b: "From My Foods" above a Select food card already says what the bookmark would.
            val bookmarks = onSaveFood != null && resolution == null && chosen == null
            // DX-20: a compact list. Without the meal control a line still separates the heading from the items.
            if (rows.isNotEmpty() && !mealControl) HorizontalDivider(color = colors.border)
            rows.forEachIndexed { rowIndex, row ->
                val item = row.foodItem()
                // LK-113: the meal control already names the meal, so the item does not repeat it.
                val showsMeal = CardMealLine.shows(item.mealType, addedMeals, mealControl)
                val packaged = resolution == null && isPackaged(row)
                Row(Modifier.fillMaxWidth().staggerIn(entering, rowIndex, AhaarlyMotion.PROPOSAL_STAGGER, 5),
                    verticalAlignment = Alignment.Top) {
                    Column(
                        Modifier.weight(1f).heightIn(min = 48.dp).clickable(enabled = enabled, onClickLabel = "Edit ${row.name}", role = Role.Button) {
                            onEdit(row)
                        }.padding(start = AhaarlySpacing.m, end = if (bookmarks) 0.dp else AhaarlySpacing.m,
                            top = AhaarlySpacing.m, bottom = AhaarlySpacing.m),
                        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs),
                    ) {
                        if (originals[row.id] != null) Text("Edit", color = colors.accent, style = MaterialTheme.typography.labelSmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                                // The bookmark at the end already says a food is from My Foods.
                                if (row.source != "my_food" || !bookmarks && chosen == null) FoodSourceIcon(row)
                                Text(row.name, style = MaterialTheme.typography.titleSmall)
                            }
                            Text("${d(row.kcal, "kcal")} kcal", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                        }
                        val amount = "${d(row.quantity, row.unit)} ${row.unit}"
                        val portion = listOfNotNull(amount, item.mealType.label.takeIf { showsMeal }, row.note?.trim()?.takeIf(String::isNotEmpty))
                            .joinToString(" · ")
                        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                            if (showsMeal) Icon(painterResource(item.mealType.icon()), null, Modifier.size(16.dp), tint = colors.muted)
                            // TalkBack still reads the meal where the card no longer shows it.
                            Text(portion, if (showsMeal) Modifier else Modifier.clearAndSetSemantics {
                                text = AnnotatedString("$amount · ${item.mealType.label}" + portion.removePrefix(amount))
                            }, color = colors.muted, style = MaterialTheme.typography.bodySmall)
                        }
                        val nutrients = com.piyushdoorwar.ahaarly.core.format.Spoken.shownMacros(
                            row.protein_g, row.carbs_g, row.fat_g, row.fiber_g, item.nutrients.size)
                        // LK-88: read in words, not as letters.
                        if (nutrients.isNotEmpty()) Text(nutrients, Modifier.semantics {
                            contentDescription = com.piyushdoorwar.ahaarly.core.format.Spoken.macros(
                                row.protein_g, row.carbs_g, row.fat_g, row.fiber_g) +
                                if (item.nutrients.isEmpty()) "" else ", ${item.nutrients.size} more nutrients"
                        }, color = colors.muted, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"))
                        originals[row.id]?.let { original ->
                            val before = foodEditChanges(original, row).joinToString(", ") { it.first }
                            if (before.isNotEmpty()) Text("Was: $before", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                        }
                        // CF-18: the app's own check beside Claude's low confidence.
                        val unlikely = if (resolution == null) row.unlikely() else null
                        if (row.confidence == "low" || unlikely != null) StatusBadge("Check this", colors.warning)
                        unlikely?.let { Text(it, color = colors.warning, style = MaterialTheme.typography.bodySmall) }
                        if (resolution == null && !copiedLocally && originals[row.id] == null) {
                            RepeatLog.find(row.repeatEntry(), logged.filter { it.id != row.id && it.isLogged() }.map { it.repeatEntry() })?.let {
                                RepeatLine(RepeatLog.line(it, com.piyushdoorwar.ahaarly.ui.components.AppClock.format))
                            }
                        }
                    }
                    // Every row keeps the bookmark's width, so the energy figures stay in one column.
                    if (bookmarks) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        when {
                            packaged || originals[row.id] != null -> Unit
                            isSaved(row) -> Icon(painterResource(AppIcons.savedFoodDone), "In My Foods", Modifier.size(20.dp), tint = colors.accent)
                            else -> com.piyushdoorwar.ahaarly.ui.components.TooltipIconButton(AppIcons.savedFood, "Save ${row.name} to My Foods",
                                colors.accent, enabled, glyphSize = 20.dp) { onSaveFood?.invoke(row) }
                        }
                    }
                }
                if (chosen != null && resolution == null) ChosenFoodReview(row, enabled, chosen)
                // CF-24: without a review sheet to follow, the card carries the whole line and Remember.
                if (fluid != null && resolution == null) FluidLine(row, drinks.firstOrNull { it.foodEntryId == row.id }, enabled, fluid,
                    onEditDrink, Modifier.padding(horizontal = AhaarlySpacing.m), compact = chosen == null,
                    volumeOnFoodLine = chosen != null)
                val hasPackagedLine = if (resolution == null) packagedLine?.invoke(row, enabled) == true else false
                if (resolution == null && !hasPackagedLine) barcodeNudge?.invoke(row, enabled)
                HorizontalDivider(color = colors.border)
            }
            val shownUnderFood = if (fluid == null || resolution != null) emptySet()
                else drinks.mapNotNull { it.foodEntryId }.filter { id -> rows.any { it.id == id } }.toSet()
            drinks.filter { it.foodEntryId !in shownUnderFood }.forEachIndexed { index, row ->
                // Drink-only review is an icon-led list; mixed food/drink review retains table rules.
                if (rows.isEmpty()) BetweenRowsDivider(index, startInset = AhaarlySpacing.m + listRowTextInset(20.dp, AhaarlySpacing.s))
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.Button, onClickLabel = "Edit ${row.label}") {
                    onEditDrink(row)
                }.padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.m), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(AppIcons.drink), null, Modifier.size(20.dp), tint = colors.muted)
                    Text(row.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(drinkDetail(row, foodDay))
                }
                if (resolution == null) UnlikelyNumbers.drink(row.volumeMl)?.let {
                    Column(Modifier.padding(start = AhaarlySpacing.m, end = AhaarlySpacing.m, bottom = AhaarlySpacing.m),
                        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
                        StatusBadge("Check this", colors.warning)
                        Text(it, color = colors.warning, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (rows.isNotEmpty()) HorizontalDivider(color = colors.border)
            }
            if (rows.size > 1) Row(
                Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.s),
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
            ) {
                Text("This meal", Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.titleSmall)
                Text("${d(rows.sumOf { it.kcal }, "kcal")} kcal", Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
            }
            if (!readWithoutAi && needsEstimateNotice(rows, drinks)) EstimateNotice(Modifier.padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.s))
            if (resolution == PROPOSAL_SUPERSEDED) {
                Text("Replaced by the proposal below", Modifier.padding(AhaarlySpacing.m), color = colors.muted)
            } else {
                if (resolution == PROPOSAL_TARGET_CHANGED) Text("This entry changed since Claude proposed this",
                    Modifier.padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.s), color = colors.warning)
                val issue = if (chosen == null) null else chosenSaveIssue(rows, drinks)
                if (chosen != null) com.piyushdoorwar.ahaarly.ui.components.ReasonLine(chosen.error?.takeUnless { chosen.saving } ?: issue,
                    Modifier.padding(start = AhaarlySpacing.m, end = AhaarlySpacing.m, top = AhaarlySpacing.s), color = colors.danger)
                Row(Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.s),
                    horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    // LK-113: the main action fills what Discard leaves.
                    if (chosen != null) {
                        val reason = reviewSaveBlockReason(chosen.saving, enabled, resolution != null, null, rows.size + drinks.size, issue, null)
                        PrimaryButton(enabled = reason == null, onClick = chosen.onSave,
                            modifier = Modifier.weight(1f).semantics { reason?.let { stateDescription = it } }) {
                            Text(if (chosen.saving) "Saving…" else if (chosen.error != null) "Retry" else "Save")
                        }
                    } else PrimaryButton(enabled = enabled, onClick = onReview, modifier = Modifier.weight(1f)) { Text(if (editCount > 0) "Review changes" else "Review and save") }
                    TextButton(enabled = enabled, onClick = onDiscard) { Text("Discard") }
                }
            }
        }
    }
}

/** CF-20, CF-22, CF-24: what a Select food card can do because no review sheet follows it. */
data class ChosenCardControls(
    /** Null when the amount on the card equals no chip. */
    val scale: Double?, val onScale: (Double) -> Unit, val onSave: () -> Unit,
    val saving: Boolean = false, val error: String? = null,
)

/** HC-11, QR-07, DH-10: the first value that cannot be saved, in words. The food's name is already on its card. */
internal fun chosenSaveIssue(rows: List<FoodEntry>, drinks: List<DrinkEntry>): String? {
    if (rows.any { !TextLimit.validFoodAmount(it.quantity) }) return QUANTITY_ISSUE
    val invalid = rows.flatMap { NutritionRules.violations(it.foodItem()) }
    if (invalid.isNotEmpty()) return outOfRange(invalid.joinToString { it.nutrient.label })
    return DRINK_VOLUME_ISSUE.takeIf { drinks.any { !validDrinkMl(it.volumeMl) } }
}

private const val QUANTITY_ISSUE = "Enter a quantity above 0, up to 100,000."
private const val DRINK_VOLUME_ISSUE = "Drink volume is outside the supported range"
private fun outOfRange(nutrients: String) = "$nutrients outside Health Connect's range"

/** CF-22, CF-24: the amount chips and the allergen lines under the food. */
@Composable
private fun ChosenFoodReview(row: FoodEntry, enabled: Boolean, chosen: ChosenCardControls) {
    val preferences = LocalFoodPreferences.current
    val report = remember(row, preferences) {
        AllergenCheck.check(preferences, allergenFood(row.name, row.brand, row.product_size, row.source, row.ingredients))
    }
    Column(Modifier.fillMaxWidth().padding(start = AhaarlySpacing.m, end = AhaarlySpacing.m, bottom = AhaarlySpacing.s),
        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
            PlanEdit.scales.forEach { option ->
                AhaarlyFilterChip(selected = chosen.scale == option, enabled = enabled,
                    onClick = { if (chosen.scale != option) chosen.onScale(option) },
                    label = { ChipLabel(PlanEdit.scaleLabel(option)) },
                    modifier = Modifier.semantics { contentDescription = PlanEdit.spokenAmount(option) })
            }
        }
        AllergenLines(report, row.name)
        if (report.dishUnmatched) AllergenDishNote()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewSheet(
    rows: List<FoodEntry>, onDismiss: () -> Unit, onEdit: (FoodEntry) -> Unit, onApprove: () -> Unit, enabled: Boolean,
    previous: FoodEntry? = null,
    drinks: List<DrinkEntry> = emptyList(), hydrationSync: Boolean = false,
    onEditDrink: ((DrinkEntry) -> Unit)? = null,
    editOriginals: Map<String, FoodEntry> = emptyMap(), revisedDrinks: List<DrinkEntry> = emptyList(),
    targetChanged: Boolean = false,
    equivalentActions: (@Composable () -> Unit)? = null,
    readWithoutAi: Boolean = false,
    saving: Boolean = false,
    saveError: String? = null,
    blockedReason: String? = null,
    fluid: FluidControls? = null,
    /** HC-21: values that come from elsewhere are taken as they are or not at all. */
    editable: Boolean = true,
    /** UC-34: the card this review opened from already carries the estimate line. */
    fromCard: Boolean = false,
) {
    var attemptedSave by remember { mutableStateOf(false) }
    val colors = LocalAhaarlyColors.current
    val records = remember(rows) { rows.map { NutritionRecordMapper.review(it.foodItem()) } }
    val issues = remember(rows) { rows.map { NutritionRules.violations(it.foodItem()) } }
    val reason = reviewSaveBlockReason(saving, enabled, targetChanged, blockedReason,
        rows.size + drinks.size + revisedDrinks.size,
        rows.zip(issues).firstOrNull { it.second.isNotEmpty() }?.let { (row, invalid) ->
            "Edit ${row.name}: check ${invalid.joinToString { it.nutrient.label }}."
        },
        (drinks + revisedDrinks).firstOrNull { !validDrinkMl(it.volumeMl) }?.let {
            "Check the drink volume for ${it.label}."
        })
    // AW-12, AW-18: worked out on every showing from the stored text and the allergies now set.
    val preferences = LocalFoodPreferences.current
    val standaloneDrinks = drinks.filter { drink -> !drink.plainWater && rows.none { it.id == drink.foodEntryId } }
    val allergens = remember(rows, standaloneDrinks, preferences) {
        rows.map { it.name to AllergenCheck.check(preferences,
            allergenFood(it.name, it.brand, it.product_size, it.source, it.ingredients)) } +
            standaloneDrinks.map { it.label to AllergenCheck.check(preferences, AllergenFood(it.label)) }
    }
    val totals = remember(records) {
        NutrientCatalog.all.associateWith { nutrient -> records.mapNotNull { it.nutrients[nutrient.key] }.takeIf { it.isNotEmpty() }?.sum() }
    }
    ModalBottomSheet(onDismissRequest = { if (!saving) onDismiss() }, containerColor = colors.surface, contentColor = colors.ink, tonalElevation = 0.dp,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.l), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            val title = when {
                editOriginals.isNotEmpty() -> "Review changes"
                drinks.isEmpty() -> "Save to Health Connect"
                records.isEmpty() && !hydrationSync -> "Review drinks"
                else -> "Review and save"
            }
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            AllergenSummary(allergens.count { it.second.warns })
            if (readWithoutAi) {
                Text("Read without AI", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                rows.mapNotNull { it.note }.distinct().forEach { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
            } else if (!fromCard && needsEstimateNotice(rows, drinks)) EstimateNotice()
            if (targetChanged) Text("This entry changed since Claude proposed this", color = colors.warning)
            previous?.let {
                Text("Previously logged · ${it.summary()} · ${it.date}", color = colors.muted)
            }
            if (records.isNotEmpty()) Text(if (editable) "Tap an item to edit it. Scroll across to see all nutrients." else "Scroll across to see all nutrients.", color = colors.muted,
                style = MaterialTheme.typography.bodyMedium)
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 540.dp)) {
                if (equivalentActions != null) item { equivalentActions() }
                if (editOriginals.isNotEmpty()) items(rows, key = { it.id }) { row ->
                    val before = editOriginals[row.id]
                    Column(Modifier.padding(vertical = AhaarlySpacing.s), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                        Text(if (before == null) "Add ${row.name}" else "Edit ${row.name}", style = MaterialTheme.typography.titleSmall)
                        if (before != null) foodEditChanges(before, row).forEach { (from, to) ->
                            Text("$from → $to", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (records.isNotEmpty()) item {
                    val nutrients = totals.keys.filter { totals[it] != null }
                    val scroll = rememberScrollState()
                    ProposalTableHeader("Nutrition", records.size,
                        records.map { it.meal }.distinct().singleOrNull()?.icon() ?: AppIcons.mealUnknown)
                    Column(Modifier.horizontalScroll(scroll).width((152 + nutrients.size * 102).dp)) {
                        Row(Modifier.padding(vertical = AhaarlySpacing.s),
                            verticalAlignment = Alignment.CenterVertically) {
                            ColumnLabel("Item / meal", Modifier.width(152.dp))
                            nutrients.forEach { ColumnLabel("${it.label} (${it.unit.symbol})", Modifier.width(102.dp).padding(end = AhaarlySpacing.s)) }
                        }
                        records.forEachIndexed { i, record ->
                            HorizontalDivider(color = colors.border)
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = !saving && editable, role = Role.Button, onClickLabel = "Edit ${record.name}") { onEdit(rows[i]) }
                                .padding(vertical = AhaarlySpacing.m), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.width(152.dp).padding(end = AhaarlySpacing.s)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                                        FoodSourceIcon(rows[i])
                                        Text(record.name, style = MaterialTheme.typography.labelLarge)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(painterResource(record.meal.icon()), null, Modifier.size(16.dp), tint = colors.muted)
                                        Text(record.meal.label, style = MaterialTheme.typography.labelMedium)
                                    }
                                    // LT-10: where this row's numbers came from.
                                    sourceBadge(rows[i].basis, rows[i].catalog_version, rows[i].my_food_id)?.let {
                                        Text(it, style = MaterialTheme.typography.labelSmall, color = colors.muted)
                                    }
                                    rows[i].source_url?.let { com.piyushdoorwar.ahaarly.ui.barcode.WebSourceLink(it) }
                                }
                                nutrients.forEach { nutrient ->
                                    val value = record.nutrients[nutrient.key]
                                    val violation = issues[i].any { it.nutrient.key == nutrient.key }
                                    Text(value?.let { d(it, nutrient.unit.symbol) } ?: "—", Modifier.width(102.dp).padding(end = AhaarlySpacing.s),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        color = if (violation) colors.danger else colors.body)
                                }
                            }
                        }
                        if (records.size > 1) {
                            HorizontalDivider(color = colors.border)
                            Row(Modifier.padding(vertical = AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
                                Text("Total", Modifier.width(152.dp), style = MaterialTheme.typography.labelLarge)
                                nutrients.forEach { Text(d(requireNotNull(totals[it]), it.unit.symbol), Modifier.width(102.dp).padding(end = AhaarlySpacing.s),
                                    style = MaterialTheme.typography.labelLarge) }
                            }
                        }
                    }
                }
                if (fluid != null && editOriginals.isEmpty()) items(rows.filter { row ->
                    row.id in fluid.candidates || row.id in fluid.restorable || row.id in fluid.noAmount || drinks.any { it.foodEntryId == row.id } }, key = { "fluid:" + it.id }) { row ->
                    Text(row.name, color = colors.body, style = MaterialTheme.typography.labelLarge)
                    FluidLine(row, drinks.firstOrNull { it.foodEntryId == row.id }, !saving, fluid, onEditDrink)
                }
                val standalone = if (fluid != null && editOriginals.isEmpty()) drinks.filter { d -> rows.none { it.id == d.foodEntryId } } else drinks
                if (standalone.isNotEmpty() || revisedDrinks.isNotEmpty()) item {
                    Text(if (hydrationSync) "Drinks · Sync to Health Connect" else "Drinks · Save to Ahaarly",
                        style = MaterialTheme.typography.titleSmall)
                    (standalone + revisedDrinks).forEach { row ->
                        val summary = "${row.label} · ${d(row.volumeMl, "mL")} mL"
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                            Icon(painterResource(AppIcons.drink), null, Modifier.size(18.dp), tint = colors.muted)
                            if (onEditDrink == null || row in revisedDrinks) Text(summary, Modifier.padding(vertical = AhaarlySpacing.s))
                            else TextButton(enabled = !saving, onClick = { onEditDrink(row) }) { Text(summary) }
                        }
                        if (!validDrinkMl(row.volumeMl)) Text(DRINK_VOLUME_ISSUE, color = colors.danger)
                    }
                }
                if (allergens.any { it.second.lines.isNotEmpty() || it.second.dishUnmatched }) item(key = "allergens") {
                    Column(Modifier.padding(vertical = AhaarlySpacing.s), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        allergens.filter { it.second.lines.isNotEmpty() }.forEach { (name, report) ->
                            if (allergens.size > 1) Text(name, color = colors.body, style = MaterialTheme.typography.labelLarge)
                            AllergenLines(report, name)
                        }
                        if (allergens.any { it.second.dishUnmatched }) AllergenDishNote()
                    }
                }
                items(rows) { row ->
                    val invalid = issues[rows.indexOf(row)]
                    if (invalid.isNotEmpty()) {
                        Text("${row.name}: ${outOfRange(invalid.joinToString { it.nutrient.label })}",
                            color = colors.danger, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            // LK-84: the save error and reason are read once when they appear.
            if (attemptedSave && !saving && saveError != null)
                Text(saveError, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.danger, style = MaterialTheme.typography.bodySmall)
            if (reason != null && reason != saveError)
                Text(reason, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (saving) colors.muted else colors.warning, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.padding(bottom = AhaarlySpacing.m), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                PrimaryButton(onClick = { attemptedSave = true; onApprove() }, enabled = reason == null,
                    modifier = Modifier.semantics { reason?.let { stateDescription = it } }) { Text(if (saving) "Saving…" else "Save") }
                TextButton(onClick = onDismiss, enabled = !saving) { Text("Back") }
            }
        }
    }
}

/** CF-11 / LK-27: one reason drives the Save gate and its accessible explanation. */
internal fun reviewSaveBlockReason(
    saving: Boolean, enabled: Boolean, targetChanged: Boolean, blockedReason: String?,
    count: Int, nutrientIssue: String?, drinkIssue: String?,
): String? = when {
    saving -> "Saving to Ahaarly. Health Connect sync follows if enabled."
    targetChanged -> "This entry changed. Close and reopen the review."
    !enabled -> blockedReason ?: "Another action is in progress. Try again when it finishes."
    count == 0 -> "Add an item before saving."
    nutrientIssue != null -> nutrientIssue
    else -> drinkIssue
}

private fun foodEditChanges(before: FoodEntry, after: FoodEntry): List<Pair<String, String>> = buildList {
    fun change(from: String, to: String) { if (from != to) add(from to to) }
    change(before.foodItem().recordName, after.foodItem().recordName)
    change("${d(before.quantity, before.unit)} ${before.unit}", "${d(after.quantity, after.unit)} ${after.unit}")
    change(MealType.fromKey(before.meal_type).label, MealType.fromKey(after.meal_type).label)
    val dateFormat = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM")
    change(LocalDate.parse(before.date).format(dateFormat), LocalDate.parse(after.date).format(dateFormat))
    fun time(row: FoodEntry) = Instant.ofEpochMilli(row.eaten_at)
        .atOffset(ZoneOffset.ofTotalSeconds(row.eaten_at_offset)).format(clockFormat)
    change(time(before), time(after))
    val old = before.foodItem().allValues()
    val new = after.foodItem().allValues()
    for (nutrient in NutrientCatalog.all) {
        if (old[nutrient.key] == new[nutrient.key]) continue
        val unit = nutrient.unit.symbol
        fun label(value: Double?): String = value?.let { "${d(it, unit)} $unit" } ?: "${nutrient.label} unreported"
        if (nutrient.key == "kcal") change(label(old[nutrient.key]), label(new[nutrient.key]))
        else change("${nutrient.label}: ${label(old[nutrient.key])}", label(new[nutrient.key]))
    }
}

@Composable
private fun EstimateNotice(modifier: Modifier = Modifier) {
    Text("Estimates, not medical advice.", modifier, color = LocalAhaarlyColors.current.muted,
        style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ProposalTableHeader(title: String, count: Int, icon: Int, photo: java.io.File? = null) {
    val colors = LocalAhaarlyColors.current
    Row(Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.m),
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
        // LK-60: the user's own meal photo takes the meal tile's place.
        if (photo != null) MealPhotoThumbnail(photo, 32.dp) else IconTile(icon)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = colors.ink)
        Text("$count ${if (count == 1) "item" else "items"}", style = MaterialTheme.typography.labelMedium, color = colors.muted)
    }
}

@Composable
private fun ColumnLabel(label: String, modifier: Modifier = Modifier) {
    // LK-59: a plain column head, sentence case in muted on the card's own surface.
    Text(label, modifier, color = LocalAhaarlyColors.current.muted, style = MaterialTheme.typography.labelMedium)
}

private fun FoodEntry.unlikely() = UnlikelyNumbers.food(name, kcal, protein_g, carbs_g, fat_g)
private fun FoodEntry.repeatEntry() = RepeatLog.Entry(name, date, eaten_at, eaten_at_offset, quantity, unit)

/** CF-17: one quiet line; nothing is blocked or asked. */
@Composable
private fun RepeatLine(text: String) {
    val colors = LocalAhaarlyColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(AppIcons.info), null, Modifier.size(16.dp), tint = colors.muted)
        Text(text, color = colors.muted, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun FoodEditor(
    row: FoodEntry, onDismiss: () -> Unit, onSave: (FoodEntry) -> Unit,
    onRemove: (() -> Unit)? = null, creating: Boolean = false,
    packagedReview: Boolean = false,
    onReviewSave: ((FoodEntry, Set<String>) -> Unit)? = null,
    busy: Boolean = false, canSubmit: Boolean = true, progress: String? = null, saveError: String? = null,
    /** CF-23: the saved food behind a Select food card; null for every other row, and once it was deleted. */
    savedFood: com.piyushdoorwar.ahaarly.core.model.MyFood? = null,
    /** CF-22, CF-24b: what a Select food card opened with and shows now; its chips are the card's own. */
    card: ChosenAmount? = null,
) {
    val item = remember(row) { row.foodItem() }
    val initialTime = remember(item) { item.eatenAt.atOffset(item.eatenAtOffset).format(clockFormat) }
    var name by rememberSaveable(row) { mutableStateOf(row.name) }
    var brand by rememberSaveable(row) { mutableStateOf(row.brand.orEmpty()) }
    var packSize by rememberSaveable(row) { mutableStateOf(row.product_size.orEmpty()) }
    val openedQuantity = remember(row) { com.piyushdoorwar.ahaarly.core.format.Numbers.editable(row.quantity, row.unit) }
    var quantity by rememberSaveable(row) { mutableStateOf(openedQuantity) }
    // CF-16: which amount chip set the quantity; typing a quantity clears it.
    // CF-24b: on a Select food card it stays null until one is tapped, because the card's own chip is shown.
    var chip by rememberSaveable(row) { mutableStateOf(if (card == null) 1.0 else null) }
    val oneQuantity = card?.quantity ?: row.quantity
    val oneUnit = card?.unit ?: row.unit
    var unit by rememberSaveable(row) { mutableStateOf(row.unit) }
    var meal by rememberSaveable(row) { mutableStateOf(item.mealType) }
    var time by rememberSaveable(row) { mutableStateOf(initialTime) }
    var date by rememberSaveable(row) { mutableStateOf(row.date) }
    var scale by rememberSaveable(row) { mutableStateOf(!creating) }
    var mealsOpen by rememberSaveable(row) { mutableStateOf(false) }
    var showExtras by rememberSaveable(row) { mutableStateOf(false) }
    val values = rememberTypedValues(row) {
        if (creating) emptyMap() else item.allValues().mapValues { (key, value) -> com.piyushdoorwar.ahaarly.core.format.Numbers.editable(value, NutrientCatalog[key]?.unit?.symbol) }
    }
    val ordered = remember(row) { NutrientCatalog.extras.sortedBy { it.key !in item.nutrients } }
    val zone = ZoneId.systemDefault()
    // CF-03, CF-16: an untouched quantity is the stored one and a chip's is exact, not the rounded text.
    val currentQuantity = when {
        chip != null && oneQuantity > 0 -> oneQuantity * requireNotNull(chip)
        quantity == openedQuantity && row.quantity > 0 -> row.quantity
        else -> quantity.nonNegative()?.takeIf(TextLimit::validFoodAmount)
    }
    val currentTime = try { LocalTime.parse(time, clockFormat) } catch (_: DateTimeParseException) { null }
    val currentDate = runCatching { LocalDate.parse(date) }.getOrNull()?.takeIf {
        it <= com.piyushdoorwar.ahaarly.core.time.DayBoundary.dayOf(Instant.now(), zone)
    }
    val fields = values.mapValues { (key, raw) ->
        raw.nonNegative()?.takeIf { Numbers.validNutrientInput(raw, NutrientCatalog[key]?.unit?.symbol) }
    }
    // CF-23: the saved food converts the amount; without one the values follow the quantity alone (CF-03).
    val unknownMeasure = savedFood != null && currentQuantity != null && unit.isNotBlank() &&
        (currentQuantity != row.quantity || unit.trim() != row.unit.trim()) && savedFood.portionRatio(currentQuantity, unit.trim()) == null
    fun valuesFor(amount: Double): Map<String, Double> {
        val shown = editedValues(item.allValues(), values, fields)
        return if (savedFood != null && scale) ChosenAmount.recalculated(savedFood, item.allValues(), shown, card?.typed.orEmpty(),
            LoggedAmount(row.quantity, row.unit), LoggedAmount(amount, unit))
        else scaleValues(item.allValues(), shown, item.quantity, amount, scale)
    }
    val validationReason = foodEntryEditReason(name, unit, currentQuantity != null, currentDate != null, currentTime != null, values, fields,
        measureValid = !unknownMeasure)
    val actionReason = when {
        busy -> progress ?: "Working…"
        !canSubmit -> saveError ?: "Another action is in progress. Try again when it finishes."
        else -> validationReason
    }
    com.piyushdoorwar.ahaarly.ui.components.FullHeightSheet({ if (!busy) onDismiss() }) {
        Column(Modifier.fillMaxSize().padding(horizontal = AhaarlySpacing.s), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            com.piyushdoorwar.ahaarly.ui.components.EditorTitle(if (creating) "Enter food manually" else "Edit item", row.name, onRemove,
                enabled = !busy && canSubmit, disabledReason = actionReason, style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                LimitedTextField(name, { name = it }, Modifier.fillMaxWidth(), limit = TextLimit.FOOD_NAME, enabled = !busy, label = { Text("Name") }, isError = name.isBlank(), singleLine = true)
                if (packagedReview) {
                    LimitedTextField(brand, { brand = it }, Modifier.fillMaxWidth(), limit = TextLimit.FOOD_NAME, enabled = !busy, label = { Text("Brand") }, singleLine = true)
                    LimitedTextField(packSize, { packSize = it }, Modifier.fillMaxWidth(), limit = TextLimit.SHORT_NAME, enabled = !busy, label = { Text("Pack size") }, singleLine = true)
                }
                // LK-99: picked, not typed; no day after today's food day.
                com.piyushdoorwar.ahaarly.ui.components.PickedDateField("Food date", date, { date = it },
                    max = com.piyushdoorwar.ahaarly.core.time.DayBoundary.dayOf(Instant.now(), zone),
                    enabled = !busy, isError = currentDate == null)
                Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    com.piyushdoorwar.ahaarly.ui.components.NumberField(quantity, { quantity = it; chip = null }, "Quantity", Modifier.weight(1f),
                        enabled = !busy, isError = currentQuantity == null)
                    LimitedTextField(unit, { unit = it }, Modifier.weight(1f), limit = TextLimit.UNIT, label = { Text("Unit") }, enabled = !busy, isError = unit.isBlank() || unknownMeasure, singleLine = true)
                }
                if (!creating && row.quantity > 0) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
                        val selected = if (card == null) chip else currentQuantity?.let {
                            card.edited(savedFood, LoggedAmount(row.quantity, row.unit), LoggedAmount(it, unit), emptyMap(), emptySet()).chip
                        }
                        PlanEdit.scales.forEach { option ->
                            AhaarlyFilterChip(selected = selected == option, enabled = !busy, onClick = {
                                // Always from the amount the editor or the card opened with, so taps never compound.
                                quantity = if (option == 1.0 && card == null) openedQuantity
                                    else com.piyushdoorwar.ahaarly.core.format.Numbers.editable(oneQuantity * option, oneUnit)
                                if (card != null) unit = oneUnit
                                scale = true
                                chip = option
                            }, label = { ChipLabel(PlanEdit.scaleLabel(option)) })
                        }
                    }
                    val shown = currentQuantity?.let(::valuesFor)
                    val kcal = shown?.get("kcal")
                    val protein = shown?.get("protein_g")
                    if (kcal != null && protein != null) Text("${d(kcal, "kcal")} kcal · ${d(protein, "g")} g protein",
                        style = MaterialTheme.typography.bodyMedium, color = LocalAhaarlyColors.current.muted)
                }
                // LK-83: one toggle target with its label.
                if (!creating) com.piyushdoorwar.ahaarly.ui.components.SwitchRow("Scale nutrients with quantity", scale,
                    { scale = it }, enabled = !busy)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    Column(Modifier.weight(1f)) {
                        TextButton(enabled = !busy, onClick = { mealsOpen = true }) { Text(meal.label) }
                        DropdownMenu(expanded = mealsOpen && !busy, onDismissRequest = { mealsOpen = false }) {
                            MealType.entries.forEach { type ->
                                DropdownMenuItem(text = { Text(type.label) },
                                    leadingIcon = { Icon(painterResource(type.icon()), null) },
                                    onClick = { meal = type; mealsOpen = false })
                            }
                        }
                    }
                    com.piyushdoorwar.ahaarly.ui.components.PickedTimeField("Time", time, { time = it }, Modifier.weight(1f),
                        enabled = !busy, isError = currentTime == null)
                }
                val nutrients = NutrientCatalog.all.filter { it.core } + if (showExtras) ordered else emptyList()
                nutrients.forEach { nutrient ->
                    val raw = values[nutrient.key].orEmpty()
                    com.piyushdoorwar.ahaarly.ui.components.NumberField(
                        raw, { values[nutrient.key] = it }, "${nutrient.label} (${nutrient.unit.symbol})", Modifier.fillMaxWidth(),
                        unit = nutrient.unit.symbol, enabled = !busy,
                        isError = (nutrient in NutrientCatalog.required || raw.isNotBlank()) && fields[nutrient.key] == null,
                    )
                }
                // CF-18: beside the values it speaks of; it never blocks Apply.
                currentQuantity?.let(::valuesFor)?.let {
                    com.piyushdoorwar.ahaarly.ui.components.ReasonLine(
                        UnlikelyNumbers.food(name, it["kcal"], it["protein_g"], it["carbs_g"], it["fat_g"]), color = LocalAhaarlyColors.current.warning)
                }
                TextButton(enabled = !busy, onClick = { showExtras = !showExtras }) { Text(if (showExtras) "Hide extra nutrients" else "More nutrients") }
            }
            if (!busy && saveError != null) Text(saveError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            com.piyushdoorwar.ahaarly.ui.components.ReasonLine(actionReason?.takeUnless { it == saveError },
                color = if (validationReason != null && !busy && canSubmit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                PrimaryButton(enabled = actionReason == null,
                    modifier = Modifier.semantics { actionReason?.let { stateDescription = it } }, onClick = {
                    val newQuantity = requireNotNull(currentQuantity)
                    val result = valuesFor(newQuantity)
                    val newDate = requireNotNull(currentDate)
                    val newTime = if (time == initialTime && date == row.date) item.eatenAt.atOffset(item.eatenAtOffset) else
                        EntryTime.resolve(newDate, currentTime, meal, Instant.now(), zone).toOffsetDateTime()
                    val edited = row.copy(date = newDate.toString(),
                        note = noteAfterEdit(row.note, row.quantity, row.unit, newQuantity, unit),
                        product_size = if (packagedReview) packSize.trim().takeIf(String::isNotBlank) else row.product_size).withItem(item.copy(
                        name = name.trim(), brand = if (packagedReview) brand.trim().takeIf(String::isNotBlank) else row.brand,
                        quantity = newQuantity, unit = unit.trim(), mealType = meal,
                        eatenAt = newTime.toInstant(), eatenAtOffset = newTime.offset,
                        kcal = result.getValue("kcal"), proteinG = result.getValue("protein_g"),
                        carbsG = result.getValue("carbs_g"), fatG = result.getValue("fat_g"), fiberG = result["fiber_g"],
                        nutrients = result.filterKeys { NutrientCatalog[it]?.core == false },
                    ))
                    // Compare the user's raw input to the displayed initial values, not the scaled result.
                    // Formatting and proportional scaling alone are not a product nutrition edit.
                    val originalValues = item.allValues()
                    val changed = (originalValues.keys + values.keys).filterTo(mutableSetOf()) { key ->
                        val initial = originalValues[key]?.let {
                            com.piyushdoorwar.ahaarly.core.format.Numbers.editable(it, NutrientCatalog[key]?.unit?.symbol)
                        }.orEmpty()
                        val raw = values[key].orEmpty()
                        raw != initial && raw.nonNegative() != initial.nonNegative()
                    }
                    // LT-10: numbers I typed are mine, whatever filled them before.
                    val sourced = if (changed.isEmpty()) edited else edited.copy(basis = "user", catalog_version = null)
                    // CF-24b: figures left alone with scaling off belong to the new amount, so they are mine as well.
                    val kept = if (card != null && !scale && (newQuantity != row.quantity || unit.trim() != row.unit.trim())) result.keys else emptySet()
                    if (onReviewSave != null) onReviewSave(sourced, changed + kept) else onSave(sourced)
                }) { Text(if (busy) progress ?: "Working…" else if (creating) "Add to chat" else "Apply") }
                TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") }
            }
        }
    }
}

/** CF-02/10 and LK-27: the same parsed input gate drives the action and its explanation. */
internal fun foodEntryEditReason(
    name: String, unit: String, quantityValid: Boolean, dateValid: Boolean, timeValid: Boolean,
    rawValues: Map<String, String>, parsedValues: Map<String, Double?>, measureValid: Boolean = true,
): String? {
    if (name.isBlank()) return "Enter a food name."
    if (!dateValid) return "Choose a valid food date today or earlier."
    if (!quantityValid) return QUANTITY_ISSUE
    if (unit.isBlank()) return "Enter a unit."
    if (!measureValid) return SavedServingIssue.MEASURE.message
    if (!timeValid) return "Enter a valid time (HH:mm)."
    for (nutrient in NutrientCatalog.all) {
        if (parsedValues[nutrient.key] != null) continue
        if (rawValues[nutrient.key].isNullOrBlank()) {
            if (nutrient in NutrientCatalog.required) return "Enter ${nutrient.label.lowercase()}. Zero is allowed."
        } else return "Enter a supported ${nutrient.label.lowercase()} value." +
            if (nutrient.core) "" else " Open More nutrients to correct it."
    }
    return null
}

private fun String.nonNegative() = com.piyushdoorwar.ahaarly.core.format.NumberText.read(this)


/**
 * DH-36, DH-39: what the review needs to show and change one food's Count in hydration switch.
 * [candidates] maps a proposed food to the mL a Not set saved food would add; [remembered] holds the foods
 * whose Remember for this food box is checked (default checked once the switch is turned On).
 */
data class FluidControls(
    val candidates: Map<String, Double> = emptyMap(),
    /** DH-36: the volume of a drink row the user switched Off, so Off can be undone. */
    val restorable: Map<String, Double> = emptyMap(),
    val remembered: Set<String> = emptySet(),
    /** DH-35a: foods that look like fluids but have no drink row; they show the note and Add amount. */
    val noAmount: Set<String> = emptySet(),
    val onAddAmount: (FoodEntry) -> Unit = {},
    val onSet: (FoodEntry, DrinkEntry?, Boolean) -> Unit,
    val onRemember: (String, Boolean) -> Unit,
)

internal fun fluidSwitchDescription(ml: Double, on: Boolean): String =
    "Count in hydration, ${d(ml, "mL")} millilitres, ${if (on) "on" else "off"}"

/** DH-36: one muted line under the item and a 48dp switch; Off removes only the drink row. */
@Composable
internal fun FluidLine(
    food: FoodEntry, drink: DrinkEntry?, enabled: Boolean, controls: FluidControls,
    onEditDrink: ((DrinkEntry) -> Unit)?, modifier: Modifier = Modifier, compact: Boolean = false,
    /** CF-24: the food's line is right above, so a volume it already says is not repeated. TalkBack still reads it. */
    volumeOnFoodLine: Boolean = false,
) {
    val colors = LocalAhaarlyColors.current
    val ml = drink?.volumeMl ?: controls.restorable[food.id] ?: controls.candidates[food.id]
    if (ml == null) {
        if (food.id in controls.noAmount) NoAmountNote(food, enabled, controls, modifier)
        return
    }
    val on = drink != null
    // DX-20: on the proposal card it is a chip; the volume and Remember are in the review sheet.
    if (compact) {
        AhaarlyFilterChip(selected = on, onClick = { controls.onSet(food, drink, !on) }, enabled = enabled,
            label = { ChipLabel("Hydration ${d(ml, "mL")} mL") },
            leadingIcon = { Icon(painterResource(if (on) AppIcons.check else AppIcons.drink), null, Modifier.size(18.dp)) },
            modifier = modifier.padding(bottom = AhaarlySpacing.xs).semantics { contentDescription = fluidSwitchDescription(ml, on) })
        return
    }
    Column(modifier) {
        // LK-83: the row is one toggle unless its text opens the drink editor; then the switch
        // keeps its own target and carries the full label, so neither is unlabelled.
        val editsDrink = drink != null && onEditDrink != null
        val toggle: (Boolean) -> Unit = { controls.onSet(food, drink, it) }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(
            if (editsDrink) Modifier else Modifier.toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = toggle)
                .semantics { contentDescription = fluidSwitchDescription(ml, on) }
        ), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            val short = volumeOnFoodLine && ChosenAmount.volumeOnFoodLine(food.quantity, food.unit, ml)
            Text(if (short) "Counts in hydration" else "Counts in hydration: ${d(ml, "mL")} mL", Modifier.weight(1f).then(
                if (editsDrink) Modifier.clickable(enabled = enabled, role = Role.Button,
                    onClickLabel = "Edit ${drink!!.label} volume") { onEditDrink!!(drink!!) }
                    .then(if (short) Modifier.semantics { contentDescription = "Counts in hydration, ${d(ml, "mL")} millilitres" } else Modifier)
                else Modifier.clearAndSetSemantics { }),
                color = colors.muted, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
            if (editsDrink) {
                Switch(checked = on, enabled = enabled, onCheckedChange = toggle,
                    modifier = Modifier.semantics { contentDescription = fluidSwitchDescription(ml, on) })
            } else {
                Switch(checked = on, enabled = enabled, onCheckedChange = null, modifier = Modifier.clearAndSetSemantics { })
            }
        }
        if (on && food.id in controls.candidates) {
            val remember = food.id in controls.remembered
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(remember, enabled = enabled, role = Role.Checkbox) {
                controls.onRemember(food.id, it)
            }, verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Checkbox(checked = remember, onCheckedChange = null, enabled = enabled)
                Text("Remember for this food", Modifier.padding(start = AhaarlySpacing.s),
                    color = colors.muted, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** DH-35a: the app's own note, with a 48dp Add amount button; it never blocks Apply. */
@Composable
private fun NoAmountNote(food: FoodEntry, enabled: Boolean, controls: FluidControls, modifier: Modifier) {
    val colors = LocalAhaarlyColors.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Text(com.piyushdoorwar.ahaarly.core.chat.FLUID_NOTE, Modifier.weight(1f), color = colors.muted,
            style = MaterialTheme.typography.labelMedium)
        TextButton(enabled = enabled, onClick = { controls.onAddAmount(food) },
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Add amount to count in hydration" }) {
            Text("Add amount")
        }
    }
}

/** LK-101: how long a discarded proposal can be brought back. Default, the operator can change it. */
internal const val DISCARD_UNDO_MS = 5_000L
internal const val DISCARDED_LINE = "Estimate discarded"
/** CF-24b: a food picked with Select food is not an estimate. */
internal const val FOOD_DISCARDED_LINE = "Food discarded"

/** LK-101: the proposal card's place while its discard waits; Undo brings the card back. */
@Composable
internal fun DiscardedLine(onUndo: () -> Unit, line: String = DISCARDED_LINE) {
    val colors = LocalAhaarlyColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {
        liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
    }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Text(line, Modifier.weight(1f), color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onUndo, modifier = Modifier.heightIn(min = 48.dp)
            .semantics { contentDescription = "Undo discard" }) { Text("Undo") }
    }
}
