package com.piyushdoorwar.ahaarly.ui.barcode

import com.piyushdoorwar.ahaarly.core.allergen.AllergenCheck
import com.piyushdoorwar.ahaarly.core.allergen.asAllergenFood
import com.piyushdoorwar.ahaarly.ui.components.AllergenLines
import com.piyushdoorwar.ahaarly.ui.components.LocalFoodPreferences
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.components.FoodLabelInsights
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import com.piyushdoorwar.ahaarly.ui.components.AhaarlyFilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.barcode.defaultBarcodeAmount
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.ui.components.FoodInitialTile
import com.piyushdoorwar.ahaarly.ui.components.icon
import com.piyushdoorwar.ahaarly.ui.day.FoodDatePicker
import com.piyushdoorwar.ahaarly.ui.foods.MyFoodEditor
import com.piyushdoorwar.ahaarly.ui.foods.number
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel

internal enum class PackagedReviewIssue(val message: String) {
    DETAILS("Complete the required product details."),
    AMOUNT("Enter a positive amount eaten."),
    NUTRITION("Nutrition exceeds supported limits. Check the amount eaten."),
    DATE("Choose today or an earlier food date."),
    TIME("Enter a valid time (HH:mm), or leave it blank."),
}

internal data class PackagedReviewValidation(
    val amount: Double? = null,
    val time: LocalTime? = null,
    val issue: PackagedReviewIssue? = null,
)

/** BC-05 / LK-27: use the same gate for disabled-state feedback and review dispatch. */
internal fun validatePackagedReview(
    food: MyFood, amount: String, time: String, day: LocalDate, today: LocalDate,
): PackagedReviewValidation {
    fun blocked(issue: PackagedReviewIssue) = PackagedReviewValidation(issue = issue)
    if (food.issues().isNotEmpty()) return blocked(PackagedReviewIssue.DETAILS)
    val quantity = amount.number()?.takeIf { it > 0 } ?: return blocked(PackagedReviewIssue.AMOUNT)
    val values = food.scale(quantity, food.unit.orEmpty()) ?: return blocked(PackagedReviewIssue.NUTRITION)
    if (values.any { (key, value) -> NutrientCatalog[key]?.let { value.isFinite() && value in 0.0..it.max } != true })
        return blocked(PackagedReviewIssue.NUTRITION)
    if (day > today) return blocked(PackagedReviewIssue.DATE)
    val parsedTime = if (time.isBlank()) null else runCatching {
        LocalTime.parse(time, DateTimeFormatter.ofPattern("H:mm").withResolverStyle(ResolverStyle.STRICT))
    }.getOrNull() ?: return blocked(PackagedReviewIssue.TIME)
    return PackagedReviewValidation(amount = quantity, time = parsedTime)
}

/** RSI-06: details edits keep the eaten amount only if its unit still denotes the same quantity. */
internal fun retainPackagedAmount(before: MyFood, after: MyFood, amount: String): String {
    val sameMeasure = before.unit == after.unit &&
        (before.unit in setOf("g", "ml") || before.portion == after.portion &&
            before.equivalent_amount == after.equivalent_amount && before.equivalent_unit == after.equivalent_unit &&
            before.size == after.size)
    return if (sameMeasure) amount else ""
}

@Composable
internal fun PackagedPortion(
    initial: BarcodeMatch,
    initialDay: LocalDate,
    today: LocalDate,
    onDismiss: () -> Unit,
    onCamera: () -> Unit,
    onReview: (BarcodeMatch, Double, LocalDate, LocalTime?, MealType, Boolean) -> Unit,
) {
    var product by remember(initial) { mutableStateOf(initial) }
    val food = product.food
    var editing by remember(initial) { mutableStateOf(food.unit == null || product.editManually || !product.fromCatalog && product.savedId == null) }
    var amount by remember(initial) { mutableStateOf(com.piyushdoorwar.ahaarly.core.format.Numbers.editable(food.defaultBarcodeAmount(), food.unit)) }
    var day by remember { mutableStateOf(initialDay) }
    var time by remember { mutableStateOf("") }
    var meal by remember { mutableStateOf(MealType.UNKNOWN) }
    var selectMeal by remember { mutableStateOf(false) }
    var saveFood by remember { mutableStateOf(false) }
    val validation = validatePackagedReview(food, amount, time, day, today)
    val issue = validation.issue
    val needsDetails = food.issues().isNotEmpty()

    if (editing) {
        MyFoodEditor(food, onDismiss = if (food.unit == null) onDismiss else ({ editing = false }),
            onSave = {
                amount = if (food.unit == null && amount.isBlank()) "" else retainPackagedAmount(food, it, amount)
                val unchanged = com.piyushdoorwar.ahaarly.ui.components.sameInsightValues(food, it)
                product = product.copy(food = it, printedServing = product.printedServing.takeIf { unchanged },
                    nutritionInsights = product.nutritionInsights.takeIf { unchanged })
                editing = false
            }, title = "Packaged food details",
            catalogNote = product.catalogNote(), onEstimate = onCamera, printedInsightServing = product.printedServing,
            catalogInsightContext = product.fromCatalog, catalogInsights = product.nutritionInsights)
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log packaged food") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s), verticalAlignment = Alignment.CenterVertically) {
                    FoodInitialTile(food.name.orEmpty())
                    Text(food.label.ifBlank { "Barcode ${food.barcode}" })
                }
                FoodLabelInsights(food, catalog = product.fromCatalog, printedServing = product.printedServing,
                    catalogInsights = product.nutritionInsights)
                product.catalogNote()?.let { Text(it) }
                if (food.source == com.piyushdoorwar.ahaarly.core.model.MyFoodSource.WEB_SEARCH)
                    WebSourceLink(food.sourceUrl)
                AllergenLines(AllergenCheck.check(LocalFoodPreferences.current, food.asAllergenFood().copy(packaged = true)),
                    food.name.orEmpty())
                if (food.serving.isNotEmpty()) Text("Nutrition per ${food.serving}")
                Text(NutrientCatalog.required.mapNotNull { nutrient ->
                    food.nutrients[nutrient.key]?.let { "${nutrient.label} ${displayAmount(it, nutrient.unit.symbol)} ${nutrient.unit.symbol}" }
                }.joinToString(" · "))
                if (needsDetails) {
                    Text("Add ${food.issues().joinToString(", ")} to continue.")
                    TextButton(onClick = { editing = true }) { Text("Enter missing details") }
                    TextButton(onClick = onCamera) { Text("Photograph the label") }
                }
                OutlinedTextField(amount, { amount = it }, colors = ahaarlyOutlinedFieldColors(), label = { Text("Amount eaten (${food.unit.orEmpty()})") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = issue == PackagedReviewIssue.AMOUNT || issue == PackagedReviewIssue.NUTRITION)
                FoodDatePicker(day, today, enabled = true) { day = it }
                // LK-99: an optional picked time; empty reads "Not set".
                com.piyushdoorwar.ahaarly.ui.components.PickedTimeField("Time, optional", time, { time = it },
                    isError = issue == PackagedReviewIssue.TIME, emptyText = "Not set")
                AhaarlyFilterChip(selectMeal, { selectMeal = !selectMeal }, label = { ChipLabel("Meal · ${meal.label}") },
                    leadingIcon = { Icon(painterResource(meal.icon()), null) })
                if (selectMeal) MealType.entries.forEach { option ->
                    TextButton(onClick = { meal = option; selectMeal = false }) { Text(option.label) }
                }
                if (product.savedId == null) {
                    Text("Save to My Foods")
                    Switch(checked = saveFood, onCheckedChange = { saveFood = it })
                }
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                issue?.let { Text(it.message, style = androidx.compose.material3.MaterialTheme.typography.bodySmall) }
                TextButton(
                    enabled = issue == null,
                    modifier = Modifier.semantics { if (issue != null) stateDescription = issue.message },
                    onClick = { if (issue == null) validation.amount?.let { onReview(product, it, day, validation.time, meal, saveFood) } },
                ) { Text("Review nutrition") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
