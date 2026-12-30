package com.piyushdoorwar.ahaarly.ui.foods

import com.piyushdoorwar.ahaarly.ui.components.LocalMessages
import com.piyushdoorwar.ahaarly.ui.components.SHORTENED
import com.piyushdoorwar.ahaarly.ui.components.rememberTypedValues
import androidx.compose.runtime.saveable.rememberSaveable
import com.piyushdoorwar.ahaarly.ui.components.LimitedTextField
import com.piyushdoorwar.ahaarly.core.text.TextLimit
import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import com.piyushdoorwar.ahaarly.core.allergen.AllergenCheck
import com.piyushdoorwar.ahaarly.core.allergen.IngredientText
import com.piyushdoorwar.ahaarly.core.allergen.asAllergenFood
import com.piyushdoorwar.ahaarly.ui.components.AllergenDishNote
import com.piyushdoorwar.ahaarly.ui.components.AllergenLines
import com.piyushdoorwar.ahaarly.ui.components.LocalFoodPreferences
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.FoodLabelInsights
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.LoggedFoodSeed
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.ServingMeasure
import com.piyushdoorwar.ahaarly.core.format.Numbers
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.ui.components.DialogHeader
import com.piyushdoorwar.ahaarly.ui.components.FullHeightSheet
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

internal const val DISCARD_CHANGES_TITLE = "Discard changes?"

/** LK-91: what the editor's fields hold, compared with what they held when it opened. */
internal fun editorSnapshot(vararg fields: Any?): List<Any?> = fields.toList()

/** QR-04: the baseline is kept as text, so a restored editor still knows what it opened with. */
internal fun hasUnsavedEdits(baseline: String, current: List<Any?>): Boolean = baseline != current.toString()

@Composable
fun MyFoodEditor(
    initial: MyFood, onDismiss: () -> Unit, onSave: (MyFood) -> Unit, title: String = "Save to My Foods",
    onBarcode: (() -> Unit)? = null, catalogNote: String? = null, onEstimate: (() -> Unit)? = null,
    saved: MyFood? = null,
    requestedEquivalent: ServingMeasure? = null,
    loggedSeed: LoggedFoodSeed? = null,
    reviewingCapture: Boolean = false,
    captureDetails: Boolean = false,
    busy: Boolean = false,
    saveError: String? = null,
    showSaveErrorOnOpen: Boolean = false,
    printedInsightServing: Double? = null,
    catalogInsightContext: Boolean = false,
    catalogInsights: com.piyushdoorwar.ahaarly.core.insight.InsightV2Result? = null,
) {
    var attemptedSave by rememberSaveable(initial) { mutableStateOf(false) }
    var barcode by rememberSaveable(initial) { mutableStateOf(initial.barcode) }
    var scanningBarcode by remember(initial) { mutableStateOf(false) }
    val scanOpener = remember(initial) { FocusRequester() }
    val nameFallback = remember(initial) { FocusRequester() }
    val barcodeFocus = rememberModalFocusOwner()
    var name by rememberSaveable(initial) { mutableStateOf(initial.name.orEmpty()) }
    var brand by rememberSaveable(initial) { mutableStateOf(initial.brand.orEmpty()) }
    var size by rememberSaveable(initial) { mutableStateOf(initial.size.orEmpty()) }
    val messages = LocalMessages.current
    var aliases by rememberSaveable(initial) { mutableStateOf(initial.aliases.joinToString(", ")) }
    var portion by rememberSaveable(initial) { mutableStateOf(initial.portion?.let(::displayAmount).orEmpty()) }
    var unit by rememberSaveable(initial) { mutableStateOf(initial.unit.orEmpty()) }
    var equivalent by rememberSaveable(initial) { mutableStateOf(initial.equivalent_amount?.let(::displayAmount).orEmpty()) }
    var equivalentUnit by rememberSaveable(initial) { mutableStateOf(initial.equivalent_unit.orEmpty()) }
    var more by rememberSaveable(initial) { mutableStateOf(false) }
    var ingredients by rememberSaveable(initial) { mutableStateOf(initial.ingredients.orEmpty()) }
    // MF-19: Not set shows as Off and stays Not set until the user touches the switch.
    var countsFluid by rememberSaveable(initial) { mutableStateOf(initial.counts_in_hydration) }
    val values = rememberTypedValues(initial) { initial.nutrients.mapValues { (key, value) -> Numbers.editable(value, NutrientCatalog[key]?.unit?.symbol) } }
    val food = if (requestedEquivalent != null) {
        initial.copy(equivalent_amount = equivalent.number(), equivalent_unit = equivalentUnit.optional())
    } else {
        val edited = initial.copy(
            name = name.optional(), brand = brand.optional(), size = size.optional(), barcode = barcode,
            // QR-07: an older, longer list stays whole until it is edited.
            aliases = if (aliases == initial.aliases.joinToString(", ")) initial.aliases else TextLimit.aliases(typedNames(aliases)),
            portion = initial.portion.takeIf { portion == it?.let(::displayAmount).orEmpty() } ?: portion.number(),
            unit = unit.optional(), equivalent_amount = equivalent.number(), equivalent_unit = equivalentUnit.optional(),
            nutrients = values.mapNotNull { (key, raw) ->
                val unchanged = initial.nutrients[key]?.takeIf { raw == Numbers.editable(it, NutrientCatalog[key]?.unit?.symbol) }
                (unchanged ?: raw.number())?.let { key to it }
            }.toMap(),
        )
        // AW-13: editing ingredients does not change the food's capture source (SC-16).
        (if (reviewingCapture) edited else edited.afterManualEdit(initial)).copy(counts_in_hydration = countsFluid,
            ingredients = if (ingredients == initial.ingredients.orEmpty()) initial.ingredients
                else ingredients.trim().takeIf(String::isNotEmpty))
    }
    val invalid = if (requestedEquivalent != null) emptyMap() else values.filter { (key, raw) ->
        raw.isNotBlank() && (!Numbers.validNutrientInput(raw, NutrientCatalog[key]?.unit?.symbol) ||
            raw.number()?.let { value -> NutrientCatalog[key]?.let { value in 0.0..it.max } } != true)
    }
    // Only the already accepted label draft can enter this review branch; ordinary
    // estimate drafts still have to scale from the original logged portion.
    val independentLabel = loggedSeed?.independentLabelReview(initial) == true
    val problems = (food.issues() + loggedSeed?.problems(food, independentLabel).orEmpty() + invalid.keys.map { NutrientCatalog[it]?.label ?: it } +
        listOfNotNull("Equivalent weight or volume".takeIf { equivalent.isNotBlank() && equivalent.number() == null },
            "Brand".takeIf { captureDetails && food.brand.isNullOrBlank() },
            "Pack size".takeIf { captureDetails && food.size.isNullOrBlank() })).distinct()
    val blockedReason = foodEditorSaveBlockReason(busy, problems,
        requestedEquivalent == null || food.supportsEquivalent(requestedEquivalent))
    val colors = LocalAhaarlyColors.current
    val fields = NutrientCatalog.all.filter {
        it in NutrientCatalog.required || it.key in initial.nutrients || it.key in saved?.nutrients.orEmpty() || more
    }

    val missingNutrients = if (captureDetails) NutrientCatalog.required.filter { it.key !in initial.nutrients } else emptyList()
    val missingIdentity = if (captureDetails) listOfNotNull("name".takeIf { initial.name.isNullOrBlank() },
        "brand".takeIf { initial.brand.isNullOrBlank() }, "size".takeIf { initial.size.isNullOrBlank() }) else emptyList()
    val missingReference = captureDetails && (initial.portion == null || initial.unit.isNullOrBlank())
    val nutrientField: @Composable (com.piyushdoorwar.ahaarly.core.model.Nutrient) -> Unit = { nutrient ->
        com.piyushdoorwar.ahaarly.ui.components.NumberField(values[nutrient.key].orEmpty(), { values[nutrient.key] = it },
            "${nutrient.label} (${nutrient.unit.symbol})", Modifier.fillMaxWidth(), unit = nutrient.unit.symbol, enabled = !busy,
            isError = nutrient.key in invalid || ((catalogNote != null || captureDetails) &&
                nutrient in NutrientCatalog.required && nutrient.key !in food.nutrients),
            // LK-89: say what is wrong under the field itself.
            supportingText = if (nutrient.key in invalid) ({ Text(com.piyushdoorwar.ahaarly.core.model.nutrientRangeError(nutrient)) }) else null)
    }
    val identityField: @Composable (String) -> Unit = { key ->
        when (key) {
            "name" -> LimitedTextField(name, { name = it }, Modifier.fillMaxWidth().focusRequester(nameFallback), limit = TextLimit.FOOD_NAME, label = { Text("Food name") },
                singleLine = true, enabled = !busy, isError = captureDetails && name.isBlank())
            "brand" -> LimitedTextField(brand, { brand = it }, Modifier.fillMaxWidth(), limit = TextLimit.FOOD_NAME, label = { Text("Brand") },
                singleLine = true, enabled = !busy, isError = captureDetails && brand.isBlank())
            "size" -> LimitedTextField(size, { size = it }, Modifier.fillMaxWidth(), limit = TextLimit.SHORT_NAME, label = { Text("Product size") },
                singleLine = true, enabled = !busy, isError = captureDetails && size.isBlank())
        }
    }
    val referenceFields: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            com.piyushdoorwar.ahaarly.ui.components.NumberField(portion, { portion = it }, "Portion", Modifier.weight(1f), enabled = !busy,
                isError = captureDetails && (portion.number() ?: 0.0) <= 0)
            LimitedTextField(unit, { unit = it }, Modifier.weight(1f), limit = TextLimit.UNIT, label = { Text("Unit") },
                singleLine = true, enabled = !busy, isError = captureDetails && unit.isBlank())
        }
    }
    // LK-91: closing after a change asks first; with no change it closes at once.
    val snapshot = editorSnapshot(name, brand, size, aliases, portion, unit, equivalent, equivalentUnit, ingredients,
        countsFluid, barcode, values.toSortedMap())
    val baseline = rememberSaveable(initial) { snapshot.toString() }
    var confirmDiscard by rememberSaveable(initial) { mutableStateOf(false) }
    val close = {
        if (!busy) {
            if (hasUnsavedEdits(baseline, snapshot)) { confirmDiscard = true } else { onDismiss() }
        }
    }
    if (confirmDiscard) AskDialog(
        onDismissRequest = { confirmDiscard = false },
        title = { Text(DISCARD_CHANGES_TITLE) },
        confirmButton = { androidx.compose.material3.TextButton({ confirmDiscard = false; onDismiss() }) {
            Text("Discard", color = colors.danger) } },
        dismissButton = { androidx.compose.material3.TextButton({ confirmDiscard = false }) { Text("Keep editing") } },
    )
    FullHeightSheet(close) {
        barcodeFocus.RestoreWhenClosed(scanningBarcode, preferFallback = barcode != null)
        DialogHeader(title, close)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = AhaarlySpacing.s),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            catalogNote?.let { Text(it, color = colors.muted) }
            FoodLabelInsights(food, capture = captureDetails || (reviewingCapture && food.source == com.piyushdoorwar.ahaarly.core.model.MyFoodSource.LABEL_PHOTO),
                printedServing = printedInsightServing.takeIf { food.sameProductValues(initial) },
                catalog = catalogInsightContext,
                catalogInsights = catalogInsights.takeIf { com.piyushdoorwar.ahaarly.ui.components.sameInsightValues(initial, food) })
            if (initial.source == com.piyushdoorwar.ahaarly.core.model.MyFoodSource.WEB_SEARCH)
                com.piyushdoorwar.ahaarly.ui.barcode.WebSourceLink(initial.sourceUrl)
            barcode?.let { Text("Barcode $it", color = colors.muted) }
            if (captureDetails && barcode == null) TextButton(enabled = !busy,
                modifier = Modifier.focusRequester(scanOpener),
                onClick = { barcodeFocus.capture(scanOpener, nameFallback); scanningBarcode = true }) {
                Text("Scan barcode (optional)")
            }
            FoodChangeSummary(saved, food)
            val allergens = AllergenCheck.check(LocalFoodPreferences.current, food.asAllergenFood())
            AllergenLines(allergens, food.name.orEmpty())
            if (allergens.dishUnmatched) AllergenDishNote()
            if (food.needsEquivalent) Text("Add a weight or volume so other amounts can be logged.", color = colors.muted)
            if (onBarcode != null) TextButton(enabled = !busy, onClick = onBarcode) { Text("Scan barcode") }
            if (onEstimate != null) TextButton(enabled = !busy, onClick = onEstimate) { Text("Estimate from label photo with AI") }
            if (requestedEquivalent != null) {
                Text(initial.label, style = MaterialTheme.typography.titleSmall)
                Text("Reference portion: ${initial.serving}", color = colors.muted)
            } else {
                if (captureDetails && (missingNutrients.isNotEmpty() || missingIdentity.isNotEmpty() || missingReference)) {
                    Text("Missing details", style = MaterialTheme.typography.titleSmall)
                    if (missingReference) referenceFields()
                    if (missingNutrients.isNotEmpty()) Text("Nutrition per reference portion", color = colors.muted)
                    missingNutrients.forEach { nutrientField(it) }
                    missingIdentity.forEach { identityField(it) }
                    Text("Existing details (editable)", style = MaterialTheme.typography.titleSmall)
                }
                listOf("name", "brand", "size").filterNot { it in missingIdentity }.forEach { identityField(it) }
                LimitedTextField(aliases, { aliases = it }, Modifier.fillMaxWidth(), limit = TextLimit.ALIASES * (TextLimit.SHORT_NAME + 2), singleLine = true, label = { Text("Aliases, separated by commas") }, enabled = !busy)
                if (!missingReference) referenceFields()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                com.piyushdoorwar.ahaarly.ui.components.NumberField(equivalent, { equivalent = it }, "Equivalent", Modifier.weight(1f), enabled = !busy)
                LimitedTextField(equivalentUnit, { equivalentUnit = it }, Modifier.weight(1f), limit = TextLimit.UNIT, label = { Text("Equivalent unit (g or mL)") }, singleLine = true, enabled = !busy)
            }
            if (requestedEquivalent == null) {
                val on = countsFluid == true
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = on, enabled = !busy, role = Role.Switch,
                    onValueChange = { countsFluid = it }), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    Column(Modifier.weight(1f)) {
                        Text("Count in hydration when logged", style = MaterialTheme.typography.bodyLarge)
                        if (!food.hasVolumePortion) Text("Needs a portion in mL or L, or a volume equivalent",
                            color = colors.muted, style = MaterialTheme.typography.bodySmall)
                    }
                    androidx.compose.material3.Switch(checked = on, onCheckedChange = null, enabled = !busy)
                }
                LimitedTextField(ingredients, { ingredients = it }, Modifier.fillMaxWidth(), limit = IngredientText.MAX,
                    label = { Text("Ingredients") },
                    placeholder = { Text("As printed on the pack, optional") }, minLines = 2, maxLines = 6, enabled = !busy)
                if (loggedSeed != null) LoggedPortionSummary(loggedSeed, food)
                // UC-37: 24dp with the column gap above a new group.
                Text("Nutrition per reference portion", Modifier.padding(top = AhaarlySpacing.l), style = MaterialTheme.typography.titleMedium)
                fields.filterNot { it in missingNutrients }.forEach { nutrientField(it) }
                com.piyushdoorwar.ahaarly.ui.components.ReasonLine(com.piyushdoorwar.ahaarly.core.nutrition.UnlikelyNumbers.food(food.name,
                    food.nutrients["kcal"], food.nutrients["protein_g"], food.nutrients["carbs_g"], food.nutrients["fat_g"]), color = colors.warning) // CF-18
                TextButton(onClick = { more = !more }) { Text(if (more) "Show fewer fields" else "More nutrients") }
            }
        }
        if ((attemptedSave || showSaveErrorOnOpen) && !busy && saveError != null) Text(saveError, color = colors.danger,
            modifier = Modifier.padding(horizontal = AhaarlySpacing.s), style = MaterialTheme.typography.bodySmall)
        com.piyushdoorwar.ahaarly.ui.components.ReasonLine(blockedReason.takeUnless { busy }, Modifier.padding(horizontal = AhaarlySpacing.s))
        PrimaryButton(enabled = blockedReason == null,
            onClick = {
                attemptedSave = true
                if (aliases != initial.aliases.joinToString(", ") && food.aliases != typedNames(aliases)) messages?.show(SHORTENED)
                onSave(food)
            }, modifier = Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.s)
                .semantics { if (!busy && blockedReason != null) stateDescription = blockedReason }) {
            Text(if (busy) "Saving…" else "Save")
        }
    }
    if (scanningBarcode) com.piyushdoorwar.ahaarly.ui.barcode.BarcodeAssociationSheet(
        food.label.ifBlank { "this product" }, onClose = { scanningBarcode = false },
        onConfirm = { code, done -> barcode = code; done(true); scanningBarcode = false })
}

@Composable
private fun LoggedPortionSummary(seed: LoggedFoodSeed, food: MyFood) {
    val colors = LocalAhaarlyColors.current
    val expected = seed.expectedValues(food)
    if (expected == null) {
        if (seed.independentLabelReview(food)) Text(
            "From the product label. Your logged ${seed.eaten.serving} cannot be compared without its weight or volume. The original log is unchanged.",
            color = colors.muted, style = MaterialTheme.typography.bodySmall)
        return
    }
    val unitText = food.equivalent_amount?.let { " (${displayAmount(it, food.equivalent_unit)} ${food.equivalent_unit})" }.orEmpty()
    Text("From your log: ${seed.eaten.serving} = ${displayAmount(seed.eaten.nutrients.getValue("kcal"), "kcal")} kcal, " +
        "so ${food.serving}$unitText = ${displayAmount(expected.getValue("kcal"), "kcal")} kcal", color = colors.muted)
    seed.differences(food).forEach { (key, value) ->
        val nutrient = NutrientCatalog[key] ?: return@forEach
        Text("${nutrient.label} · Differs from your log (${displayAmount(value, nutrient.unit.symbol)} ${nutrient.unit.symbol})",
            color = colors.warning, style = MaterialTheme.typography.bodySmall)
    }
}

internal fun String.number(): Double? = com.piyushdoorwar.ahaarly.core.format.NumberText.read(this)
private fun String.optional(): String? = trim().takeIf(String::isNotBlank)

/** LK-27: keep the explanation and the save gate driven by the same validation. */
internal fun foodEditorSaveBlockReason(busy: Boolean, problems: List<String>, supportsEquivalent: Boolean): String? = when {
    busy -> "Saving…"
    problems.isNotEmpty() -> "Check: " + problems.joinToString(", ")
    !supportsEquivalent -> "Enter an equivalent in the requested measure."
    else -> null
}

/** The other names as typed, before QR-07 cuts them. */
private fun typedNames(text: String): List<String> = text.split(',').map(String::trim).filter(String::isNotEmpty).distinct()
