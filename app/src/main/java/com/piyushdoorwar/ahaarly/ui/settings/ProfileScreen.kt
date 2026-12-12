package com.piyushdoorwar.ahaarly.ui.settings

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import kotlinx.serialization.json.Json
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.ui.components.PhotoSelectionSheet
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.SelectField
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.io.File
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.Instant
import java.time.ZoneId
import java.time.Year
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ProfileScreen(
    vm: SettingsViewModel, email: String, onBack: () -> Unit,
    updateNotice: (@Composable () -> Unit)? = null, onSaved: () -> Unit = onBack,
) {
    val preferences by vm.settings.collectAsStateWithLifecycle()
    val action by vm.profileAction.collectAsStateWithLifecycle()
    val settings = preferences ?: return
    val saved = settings.aboutMe
    val colors = LocalAhaarlyColors.current
    var name by rememberSaveable { mutableStateOf(settings.profileName) }
    val photo = settings.profilePhoto?.let(vm::profilePhoto)
    var choosePhoto by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        uri?.let(vm::replaceProfilePhoto)
    }
    var birthYear by rememberSaveable { mutableStateOf(saved.birthYear?.toString().orEmpty()) }
    var sex by rememberSaveable { mutableStateOf(saved.sex) }
    var goal by rememberSaveable { mutableStateOf(saved.goal) }
    var calories by rememberSaveable { mutableStateOf(saved.calorieTarget?.toString().orEmpty()) }
    var protein by rememberSaveable { mutableStateOf(saved.proteinTarget?.toString().orEmpty()) }
    val dashboardTargets = settings.dashboard.targetsOn(DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault()))
    var fluids by rememberSaveable { mutableStateOf(dashboardTargets.fluids?.toString().orEmpty()) }
    var steps by rememberSaveable { mutableStateOf(dashboardTargets.steps?.toString().orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(saved.notes) }
    var foodPreferences by rememberSaveable(stateSaver = Saver<FoodPreferences, String>(
        save = { Json.encodeToString(it) }, restore = { Json.decodeFromString<FoodPreferences>(it) },
    )) { mutableStateOf(saved.foodPreferences) }
    val thisYear = Year.now().value
    val year = birthYear.trim().toIntOrNull()
    val yearInvalid = birthYear.isNotBlank() && (year == null || year !in 1900..thisYear)
    val caloriesInvalid = calories.isNotBlank() && calories.trim().toIntOrNull()?.let { it in 500..10000 } != true
    val proteinInvalid = protein.isNotBlank() && protein.trim().toIntOrNull()?.let { it in 1..1000 } != true
    val fluidsInvalid = fluids.isNotBlank() && (fluids.trim().toIntOrNull() ?: 0) <= 0
    val stepsInvalid = steps.isNotBlank() && (steps.trim().toIntOrNull() ?: 0) <= 0
    val blockReason = profileBlockReason(birthYear, calories, protein, fluids, steps, thisYear)
    val numbers = KeyboardOptions(keyboardType = KeyboardType.Number)

    SettingsPage("Profile", onBack) {
        if (updateNotice != null) item { updateNotice() }
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ProfileAvatar(name, photo, 84.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { choosePhoto = true },
                        enabled = !action.busy) { Text("Change photo") }
                    if (photo != null) TextButton(onClick = { vm.replaceProfilePhoto(null) }, enabled = !action.busy) {
                        Text("Remove photo")
                    }
                }
            }
        }
        item {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") },
                singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        }
        item {
            OutlinedTextField(email, {}, Modifier.fillMaxWidth(), label = { Text("Email address") },
                readOnly = true, singleLine = true)
        }
        item {
            Text("About me", style = MaterialTheme.typography.titleMedium)
            Text("Claude sees this in every food chat to tailor estimates and suggestions. Everything is optional " +
                "and stays on this phone until it is sent with a chat.", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
        item {
            OutlinedTextField(birthYear, { birthYear = it }, Modifier.fillMaxWidth(), label = { Text("Birth year") },
                singleLine = true, keyboardOptions = numbers, isError = yearInvalid,
                supportingText = if (yearInvalid) ({ Text("Enter a year between 1900 and $thisYear") }) else null)
        }
        item {
            SelectField("Sex", sex, listOf(null to "Optional") + AboutMe.SEXES.map {
                it to it.replaceFirstChar(Char::uppercase)
            }) { sex = it }
        }
        item {
            SelectField("Goal", goal, listOf(null to "Optional") + AboutMe.GOALS.map { (key, label) ->
                key to label.replaceFirstChar(Char::uppercase)
            }) { goal = it }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(calories, { calories = it }, Modifier.weight(1f), label = { Text("Calories per day") },
                    singleLine = true, keyboardOptions = numbers, isError = caloriesInvalid, suffix = { Text("kcal") })
                OutlinedTextField(protein, { protein = it }, Modifier.weight(1f), label = { Text("Protein per day") },
                    singleLine = true, keyboardOptions = numbers, isError = proteinInvalid, suffix = { Text("g") })
            }
        }
        item {
            FoodPreferencesFields(foodPreferences, enabled = !action.busy, onChange = { foodPreferences = it })
        }
        item {
            OutlinedTextField(notes, { notes = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Anything else") },
                placeholder = { Text("Usual meal times, preferred portion sizes…") }, minLines = 3, enabled = !action.busy,
                supportingText = { Text(if (notes.length > 300) "Existing notes retained; edits have a 300-character limit." else "${notes.length}/300") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        }
        item {
            Text("Dashboard targets", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(fluids, { fluids = it }, Modifier.fillMaxWidth(), label = { Text("Fluids per day") },
                singleLine = true, keyboardOptions = numbers, isError = fluidsInvalid, suffix = { Text("mL") })
            OutlinedTextField(steps, { steps = it }, Modifier.fillMaxWidth(), label = { Text("Steps per day") },
                singleLine = true, keyboardOptions = numbers, isError = stepsInvalid)
        }
        item {
            action.error?.let { Text(it, color = colors.warning,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            val feedback = if (action.busy) action.pending ?: "Please wait…" else blockReason
            feedback?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            PrimaryButton(
                onClick = {
                    vm.saveProfile(name,
                        AboutMe(year, sex, goal, calories.trim().toIntOrNull(), protein.trim().toIntOrNull(), notes.trim(), foodPreferences),
                        fluids.trim().toIntOrNull(), steps.trim().toIntOrNull(), onSaved)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !action.busy && blockReason == null,
            ) { Text(if (action.busy && action.pending == "Saving your profile…") "Saving…" else "Save") }
        }
    }
    if (choosePhoto) PhotoSelectionSheet(
        onClose = { choosePhoto = false },
        onChoose = {
            choosePhoto = false
            picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        },
        single = true,
    )
}

@Composable
internal fun ProfileAvatar(name: String, photo: File?, size: Dp) {
    val colors = LocalAhaarlyColors.current
    val bitmap by produceState<ImageBitmap?>(null, photo) {
        value = null
        if (photo != null) value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(photo.path)?.asImageBitmap()
        }
    }
    val initials = name.split(Regex("\\s+")).filter(String::isNotEmpty).take(2)
        .joinToString("") { it.first().uppercase() }
    Box(Modifier.size(size).clip(CircleShape).background(colors.primaryTint), contentAlignment = Alignment.Center) {
        val image = bitmap
        when {
            image != null -> Image(image, contentDescription = null, Modifier.size(size), contentScale = ContentScale.Crop)
            initials.isNotEmpty() -> Text(
                initials,
                style = if (size >= 84.dp) MaterialTheme.typography.headlineSmall.copy(fontSize = 27.sp)
                    else MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                color = colors.accent,
            )
            else -> Icon(painterResource(AppIcons.person), contentDescription = null,
                modifier = Modifier.size(if (size >= 84.dp) 36.dp else 22.dp), tint = colors.accent)
        }
    }
}
