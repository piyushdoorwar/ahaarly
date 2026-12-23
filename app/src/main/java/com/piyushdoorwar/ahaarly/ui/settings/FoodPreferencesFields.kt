package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.allergen.AllergenCheck
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import com.piyushdoorwar.ahaarly.ui.components.AhaarlyFilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import com.piyushdoorwar.ahaarly.core.model.PreferenceCatalog
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.util.Locale
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel
import com.piyushdoorwar.ahaarly.ui.components.AppNavigationRow

@Composable
internal fun FoodPreferencesFields(value: FoodPreferences, enabled: Boolean, showTitle: Boolean = true, onChange: (FoodPreferences) -> Unit) {
    val colors = LocalAhaarlyColors.current
    var countryOpen by rememberSaveable { mutableStateOf(false) }
    var avoided by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        if (showTitle) Text("Food preferences", style = MaterialTheme.typography.titleMedium)
        Text(AllergenCheck.PREFERENCES_TEXT,
            color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        // MP-61: at least one meal stays selected; these become the Meal plan tab's slot tabs.
        PreferenceChips("Meals I plan", PreferenceCatalog.mealSlots, value.mealSlots, enabled) {
            if (it.isNotEmpty()) onChange(value.copy(mealSlots = it))
        }
        PreferenceChips("Allergies", PreferenceCatalog.allergies, value.allergies, enabled) {
            onChange(value.copy(allergies = it))
        }
        if ("other" in value.allergies) OutlinedTextField(value.otherAllergy,
            { onChange(value.copy(otherAllergy = it.take(80))) }, Modifier.fillMaxWidth(),
            enabled = enabled, label = { Text("Other allergy") }, singleLine = true, colors = ahaarlyOutlinedFieldColors(),
            supportingText = { Text(AllergenCheck.OTHER_HELPER) })
        Text("Diet", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            val options = PreferenceCatalog.diets + listOfNotNull(value.diet?.takeUnless { it in PreferenceCatalog.diets }?.let { it to it })
            options.forEach { (id, label) ->
                AhaarlyFilterChip(selected = value.diet == id, onClick = { onChange(value.copy(diet = id.takeUnless { it == value.diet })) },
                    label = { ChipLabel(label) }, enabled = enabled)
            }
        }
        PreferenceChips("Diet restrictions", PreferenceCatalog.addOns, value.addOns, enabled) {
            onChange(value.copy(addOns = it))
        }
        PreferenceChips("Focus", PreferenceCatalog.focuses, value.focus, enabled) {
            onChange(value.copy(focus = it))
        }
        // MP-01 Country: one LK-43 row that opens the searchable list; "Not set" in the list clears it.
        AppNavigationRow("Country", { countryOpen = true },
            detail = value.country?.let { PreferenceCatalog.countryLabel(it) } ?: "Not set", enabled = enabled)
        PreferenceChips("Cuisines I eat", PreferenceCatalog.cuisines, value.cuisines, enabled) {
            onChange(value.copy(cuisines = it))
        }
        if ("other" in value.cuisines) OutlinedTextField(value.otherCuisine,
            { onChange(value.copy(otherCuisine = it.take(80))) }, Modifier.fillMaxWidth(),
            enabled = enabled, label = { Text("Other cuisine") }, singleLine = true, colors = ahaarlyOutlinedFieldColors())
        Text("Foods I avoid", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        Text("Dislikes, not allergies. Tap a chip to remove it.", color = colors.muted, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            value.avoidedFoods.forEach { food ->
                AhaarlyFilterChip(selected = true, onClick = { onChange(value.copy(avoidedFoods = value.avoidedFoods - food)) },
                    label = { ChipLabel("$food ×") }, enabled = enabled)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            // LK-90: Done adds the food, as Add does.
            OutlinedTextField(avoided, { avoided = it.take(40) }, Modifier.weight(1f),
                label = { Text("Add a food") }, enabled = enabled, singleLine = true, colors = ahaarlyOutlinedFieldColors(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = {
                    if (enabled && value.withAvoidedFood(avoided) != value) { onChange(value.withAvoidedFood(avoided)); avoided = "" }
                }))
            TextButton(enabled = enabled && value.withAvoidedFood(avoided) != value, onClick = {
                onChange(value.withAvoidedFood(avoided)); avoided = ""
            }) { Text("Add") }
        }
    }
    if (countryOpen) CountryPicker(value.country, { countryOpen = false }) {
        onChange(value.copy(country = it)); countryOpen = false
    }
}

@Composable
private fun PreferenceChips(title: String, options: Map<String, String>, selected: Set<String>,
    enabled: Boolean, onChange: (Set<String>) -> Unit) {
    Column {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            (options + (selected - options.keys).associateWith { it }).forEach { (id, label) ->
                AhaarlyFilterChip(selected = id in selected, onClick = {
                    onChange(if (id in selected) selected - id else selected + id)
                }, label = { ChipLabel(label) }, enabled = enabled)
            }
        }
    }
}

@Composable
private fun CountryPicker(current: String?, onDismiss: () -> Unit, onSelect: (String?) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val countries = remember { PreferenceCatalog.countries() }
    val filtered = countries.filter { (code, label) ->
        label.contains(query.trim(), ignoreCase = true) || code.equals(query.trim(), ignoreCase = true)
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Country") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search countries") }, singleLine = true, colors = ahaarlyOutlinedFieldColors())
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                item(key = "not-set") {
                    TextButton(onClick = { onSelect(null) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (current == null) "Not set (selected)" else "Not set")
                    }
                }
                items(filtered, key = { it.first }) { (code, label) ->
                    TextButton(onClick = { onSelect(code) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (code == current) "$label (selected)" else label)
                    }
                }
                if (filtered.isEmpty()) item { Text("No matching countries.", Modifier.padding(AhaarlySpacing.s)) }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
