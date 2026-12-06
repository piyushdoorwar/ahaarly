package com.piyushdoorwar.ahaarly.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.Year

/** HX-05: optional facts and goals, sent as a short cached block with every chat. */
@Composable
fun AboutMeScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val saved = settings?.aboutMe ?: return
    AboutMeForm(saved, onBack) { vm.setAboutMe(it); onBack() }
}

@Composable
private fun AboutMeForm(saved: AboutMe, onBack: () -> Unit, onSave: (AboutMe) -> Unit) {
    val colors = LocalAhaarlyColors.current
    var birthYear by rememberSaveable { mutableStateOf(saved.birthYear?.toString().orEmpty()) }
    var sex by rememberSaveable { mutableStateOf(saved.sex) }
    var goal by rememberSaveable { mutableStateOf(saved.goal) }
    var calories by rememberSaveable { mutableStateOf(saved.calorieTarget?.toString().orEmpty()) }
    var protein by rememberSaveable { mutableStateOf(saved.proteinTarget?.toString().orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(saved.notes) }
    val thisYear = Year.now().value
    val year = birthYear.trim().toIntOrNull()
    val yearInvalid = birthYear.isNotBlank() && (year == null || year !in 1900..thisYear)
    val caloriesInvalid = calories.isNotBlank() && calories.trim().toIntOrNull()?.let { it in 500..10000 } != true
    val proteinInvalid = protein.isNotBlank() && protein.trim().toIntOrNull()?.let { it in 1..1000 } != true
    val numbers = KeyboardOptions(keyboardType = KeyboardType.Number)

    SettingsPage("About me", onBack) {
        item {
            Text("Claude sees this in every food chat to tailor estimates and suggestions. Everything is optional " +
                "and stays on this phone until it is sent with a chat.", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
        item {
            OutlinedTextField(birthYear, { birthYear = it }, Modifier.fillMaxWidth(), label = { Text("Birth year") },
                singleLine = true, keyboardOptions = numbers, isError = yearInvalid,
                supportingText = if (yearInvalid) ({ Text("Enter a year between 1900 and $thisYear") }) else null)
        }
        item { Options("Sex", AboutMe.SEXES.associateWith { it.replaceFirstChar(Char::uppercase) }, sex) { sex = it } }
        item { Options("Goal", AboutMe.GOALS.mapValues { it.value.replaceFirstChar(Char::uppercase) }, goal) { goal = it } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(calories, { calories = it }, Modifier.weight(1f), label = { Text("Calories per day") },
                    singleLine = true, keyboardOptions = numbers, isError = caloriesInvalid, suffix = { Text("kcal") })
                OutlinedTextField(protein, { protein = it }, Modifier.weight(1f), label = { Text("Protein per day") },
                    singleLine = true, keyboardOptions = numbers, isError = proteinInvalid, suffix = { Text("g") })
            }
        }
        item {
            OutlinedTextField(notes, { notes = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("Diet notes") },
                placeholder = { Text("Vegetarian, no peanuts, usually skip breakfast…") }, minLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        }
        item {
            PrimaryButton(
                onClick = {
                    onSave(AboutMe(year, sex, goal, calories.trim().toIntOrNull(), protein.trim().toIntOrNull(), notes.trim()))
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !yearInvalid && !caloriesInvalid && !proteinInvalid,
            ) { Text("Save") }
        }
    }
}

/** One choice or none: tapping the selected chip clears it. */
@Composable
private fun Options(title: String, options: Map<String, String>, selected: String?, onSelect: (String?) -> Unit) {
    val colors = LocalAhaarlyColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (key, label) ->
                FilterChip(
                    selected = selected == key, onClick = { onSelect(if (selected == key) null else key) },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.primaryTint, selectedLabelColor = colors.accent,
                    ),
                )
            }
        }
    }
}
