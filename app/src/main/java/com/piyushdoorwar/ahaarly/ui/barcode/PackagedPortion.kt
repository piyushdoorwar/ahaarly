package com.piyushdoorwar.ahaarly.ui.barcode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.barcode.defaultBarcodeAmount
import com.piyushdoorwar.ahaarly.core.model.MealType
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
    var editing by remember { mutableStateOf(food.unit == null || !product.fromCatalog && product.savedId == null) }
    var amount by remember(food) { mutableStateOf(com.piyushdoorwar.ahaarly.core.format.Numbers.editable(food.defaultBarcodeAmount(), food.unit)) }
    var day by remember { mutableStateOf(initialDay) }
    var time by remember { mutableStateOf("") }
    var meal by remember { mutableStateOf(MealType.UNKNOWN) }
    var selectMeal by remember { mutableStateOf(false) }
    var saveFood by remember { mutableStateOf(false) }
    val parsedAmount = amount.number()?.takeIf { it > 0 }
    val parsedTime = runCatching { LocalTime.parse(time, DateTimeFormatter.ofPattern("H:mm")) }.getOrNull()
    val needsDetails = food.issues().isNotEmpty()

    if (editing) {
        MyFoodEditor(food, onDismiss = if (food.unit == null) onDismiss else ({ editing = false }),
            onSave = { product = product.copy(food = it); editing = false }, title = "Packaged food details",
            catalogNote = product.catalogNote(), onEstimate = onCamera)
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log packaged food") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FoodInitialTile(food.name.orEmpty())
                    Text(food.label.ifBlank { "Barcode ${food.barcode}" })
                }
                product.catalogNote()?.let { Text(it) }
                if (food.source == com.piyushdoorwar.ahaarly.core.model.MyFoodSource.WEB_SEARCH)
                    WebSourceLink(food.sourceUrl)
                if (food.serving.isNotEmpty()) Text("Nutrition per ${food.serving}")
                Text(NutrientCatalog.required.mapNotNull { nutrient ->
                    food.nutrients[nutrient.key]?.let { "${nutrient.label} ${displayAmount(it, nutrient.unit.symbol)} ${nutrient.unit.symbol}" }
                }.joinToString(" · "))
                if (needsDetails) {
                    Text("Add ${food.issues().joinToString(", ")} to continue.")
                    TextButton(onClick = { editing = true }) { Text("Enter missing details") }
                    TextButton(onClick = onCamera) { Text("Snap nutrition label for AI") }
                }
                OutlinedTextField(amount, { amount = it }, label = { Text("Amount eaten (${food.unit.orEmpty()})") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                FoodDatePicker(day, today, enabled = true) { day = it }
                OutlinedTextField(time, { time = it }, label = { Text("Time (HH:mm), optional") },
                    singleLine = true, isError = time.isNotBlank() && parsedTime == null)
                FilterChip(selectMeal, { selectMeal = !selectMeal }, label = { Text("Meal · ${meal.label}") },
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
            TextButton(
                enabled = !needsDetails && parsedAmount != null && (time.isBlank() || parsedTime != null),
                onClick = { parsedAmount?.let { onReview(product, it, day, parsedTime, meal, saveFood) } },
            ) { Text("Review nutrition") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
