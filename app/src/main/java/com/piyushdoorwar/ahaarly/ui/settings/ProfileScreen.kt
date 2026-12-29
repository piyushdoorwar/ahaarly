package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.ui.components.ScreenFade
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.heading
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import com.piyushdoorwar.ahaarly.ui.components.CompactInfoGroup
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import kotlinx.serialization.json.Json
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.piyushdoorwar.ahaarly.ui.components.rememberModalEntryFocus
import com.piyushdoorwar.ahaarly.ui.components.rememberModalFocusOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.components.AppNavigationRow
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel
import com.piyushdoorwar.ahaarly.ui.components.AhaarlyFilterChip
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.core.goal.BodyField
import com.piyushdoorwar.ahaarly.core.goal.BodyKind
import com.piyushdoorwar.ahaarly.core.goal.BodyTyped
import com.piyushdoorwar.ahaarly.core.goal.CalorieGoal
import com.piyushdoorwar.ahaarly.core.goal.Reading
import com.piyushdoorwar.ahaarly.core.goal.GoalOutcome
import com.piyushdoorwar.ahaarly.core.goal.ProteinGoal
import com.piyushdoorwar.ahaarly.core.goal.ProteinOutcome
import com.piyushdoorwar.ahaarly.data.goal.goalInputs
import com.piyushdoorwar.ahaarly.data.goal.proteinOutcome
import com.piyushdoorwar.ahaarly.data.prefs.RETYPED_MEASURE
import com.piyushdoorwar.ahaarly.data.prefs.withSavedDates
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.ui.components.PhotoSelectionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.SelectField
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTextTokens
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.ahaarlyOutlinedFieldColors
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
    vm: SettingsViewModel, email: String, onBack: () -> Unit, openSettings: () -> Unit,
    updateNotice: (@Composable () -> Unit)? = null, onSaved: () -> Unit = {},
    leaveRequest: (() -> Unit)? = null, onLeaveHandled: () -> Unit = {},
    /** PR-19: shows only this page, as Daily targets on the Dashboard tab; Back and Save leave by onBack. */
    fixedSection: String? = null,
    signingOut: Boolean = false, accountActionBusy: Boolean = false, onSignOut: () -> Unit = {},
) {
    val preferences by vm.settings.collectAsStateWithLifecycle()
    val action by vm.profileAction.collectAsStateWithLifecycle()
    val settings = preferences ?: return
    val saved = settings.aboutMe
    val colors = LocalAhaarlyColors.current
    var name by rememberSaveable { mutableStateOf(settings.profileName) }
    val photo = settings.profilePhoto?.let(vm::profilePhoto)
    var choosePhoto by rememberSaveable { mutableStateOf(false) }
    var photoActions by rememberSaveable { mutableStateOf(false) }
    var pickerPending by rememberSaveable { mutableStateOf(false) }
    val photoOpener = remember { FocusRequester() }
    val photoFocus = rememberModalFocusOwner()
    // The system picker has its own window. Keep the original avatar action
    // as owner until its result and any immediate photo write have settled.
    photoFocus.RestoreWhenClosed(photoActions || choosePhoto || pickerPending || action.busy)
    // LK-78: a thin ring runs around the avatar while a new or removed photo saves.
    var photoSaving by remember { mutableStateOf(false) }
    LaunchedEffect(action.busy) { if (!action.busy) photoSaving = false }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        uri?.let { photoSaving = true; vm.replaceProfilePhoto(it) }
        pickerPending = false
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
    // CG-11, PT-12: one mode for calories and protein; null until the user taps it, so CG-12 still applies.
    var modeDraft by rememberSaveable { mutableStateOf<String?>(null) }
    // PT-01, CG-16a: the strength answer and the optional weight and height are part of the same draft.
    var strength by rememberSaveable { mutableStateOf(saved.strength) }
    // CG-24: null while untouched, so a shown Health Connect reading never enters the draft.
    var weightDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var heightDraft by rememberSaveable { mutableStateOf<String?>(null) }
    // CG-13: a missing-input row opens Personal information in the same visit; Back returns to Daily targets.
    var detailReturn by rememberSaveable { mutableStateOf<String?>(null) }
    // PR-16/18: the three pages share one draft, so edits survive moving between them.
    var sectionKey by rememberSaveable { mutableStateOf(fixedSection) }
    val section = ProfileSection.fromKey(sectionKey)
    val savedGlass = settings.dashboard.quickGlassMl
    fun glassText(ml: Double) = if (ml % 1.0 == 0.0) ml.toInt().toString() else ml.toString()
    var glass by rememberSaveable { mutableStateOf(glassText(savedGlass)) }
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
    val glassParsed = glassSizeInput(glass)
    val glassIssue = glassSizeIssue(glassParsed)
    val mode = modeDraft ?: saved.mode
    val automatic = mode == CalorieGoal.AUTOMATIC
    val weightReason = weightIssue(weightDraft.orEmpty())
    val heightReason = heightIssue(heightDraft.orEmpty())
    val bodyReadings by vm.bodyReadings.collectAsStateWithLifecycle()
    val savedWeight = saved.weightKg?.let { Reading(it, saved.weightSavedAt ?: 0L) }
    val savedHeight = saved.heightCm?.let { Reading(it, saved.heightSavedAt ?: 0L) }
    val weightReadings = bodyReadings?.weights.orEmpty()
    val heightReadings = bodyReadings?.heights.orEmpty()
    val weightTyped = BodyField.typedToSave(BodyKind.WEIGHT, weightDraft, savedWeight, weightReadings)
    val heightTyped = BodyField.typedToSave(BodyKind.HEIGHT, heightDraft, savedHeight, heightReadings)
    val blockReason = profileBlockReason(birthYear, if (automatic) "" else calories, if (automatic) "" else protein, fluids, steps, thisYear)
        ?: weightReason ?: heightReason ?: glassIssue
    // CG-11: in Automatic mode the hidden field keeps the last Fixed number for the profile sync (CG-20).
    val calorieTargetToSave = if (automatic) calories.trim().toIntOrNull()?.takeIf { it in 500..10000 } ?: saved.calorieTarget
        else calories.trim().toIntOrNull()
    val proteinTargetToSave = if (automatic) protein.trim().toIntOrNull()?.takeIf { it in 1..1000 } ?: saved.proteinTarget
        else protein.trim().toIntOrNull()
    // CG-12: a tap chooses; so does typing a Fixed number. Otherwise the stored choice stays as it is.
    val chosenMode = modeDraft ?: CalorieGoal.FIXED.takeIf {
        !automatic && (calories.trim() != saved.calorieTarget?.toString().orEmpty() ||
            protein.trim() != saved.proteinTarget?.toString().orEmpty())
    }
    val draftAbout = AboutMe(year, sex, goal, calorieTargetToSave, proteinTargetToSave, notes.trim(), foodPreferences,
        calorieMode = chosenMode ?: saved.calorieMode, weightKg = weightTyped.value, heightCm = heightTyped.value,
        weightSavedAt = RETYPED_MEASURE.takeIf { weightTyped.retyped }, heightSavedAt = RETYPED_MEASURE.takeIf { heightTyped.retyped },
        proteinMode = chosenMode ?: saved.proteinMode, strength = strength)
    // LK-90: Next moves to the following field; the last target field says Done.
    val numbers = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = androidx.compose.ui.text.input.ImeAction.Next)
    // CG-13: the Automatic section follows the values on screen, with today's Health Connect readings.
    val today = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault())
    val goalReadings by vm.goalReadings.collectAsStateWithLifecycle()
    val grantedPermissions by vm.permissions.collectAsStateWithLifecycle()
    val healthAvailable = remember {
        runCatching { vm.gateway.availability() == HealthConnectGateway.Availability.AVAILABLE }.getOrDefault(false)
    }
    val missingGoalPermissions = vm.goalPermissions() - grantedPermissions
    val goalPermissionLauncher = rememberLauncherForActivityResult(vm.gateway.permissionContract()) { vm.goalPermissionsChanged() }
    val showsTargets = sectionKey == ProfileSection.TARGETS.key
    LaunchedEffect(showsTargets, automatic) {
        if (showsTargets && automatic) {
            vm.refreshPermissions()
            vm.loadGoalReadings()
        }
    }
    val readingsToday = goalReadings?.takeIf { it.day == today }
    val goalPreview: GoalOutcome? = if (!automatic || (healthAvailable && readingsToday == null)) null
        else CalorieGoal.compute(goalInputs(withSavedDates(saved, draftAbout, System.currentTimeMillis()), readingsToday), today)
    val proteinPreview: ProteinOutcome? = if (!automatic || (healthAvailable && readingsToday == null)) null
        else proteinOutcome(withSavedDates(saved, draftAbout, System.currentTimeMillis()), readingsToday, today)

    val dirty = name.trim() != settings.profileName.trim() ||
        birthYear.trim() != saved.birthYear?.toString().orEmpty() || sex != saved.sex || goal != saved.goal ||
        calories.trim() != saved.calorieTarget?.toString().orEmpty() ||
        strength != saved.strength ||
        protein.trim() != saved.proteinTarget?.toString().orEmpty() ||
        fluids.trim() != dashboardTargets.fluids?.toString().orEmpty() ||
        steps.trim() != dashboardTargets.steps?.toString().orEmpty() ||
        notes.trim() != saved.notes.trim() || foodPreferences != saved.foodPreferences ||
        (glassParsed ?: Double.NaN) != savedGlass ||
        mode != saved.mode || weightTyped != BodyTyped(saved.weightKg) || heightTyped != BodyTyped(saved.heightCm) ||
        weightReason != null || heightReason != null
    fun resetDrafts() {
        name = settings.profileName; birthYear = saved.birthYear?.toString().orEmpty(); sex = saved.sex; goal = saved.goal
        calories = saved.calorieTarget?.toString().orEmpty(); protein = saved.proteinTarget?.toString().orEmpty()
        fluids = dashboardTargets.fluids?.toString().orEmpty(); steps = dashboardTargets.steps?.toString().orEmpty()
        notes = saved.notes; foodPreferences = saved.foodPreferences; glass = glassText(savedGlass)
        modeDraft = null; strength = saved.strength; weightDraft = null; heightDraft = null; detailReturn = null
    }
    var discard by rememberSaveable { mutableStateOf(false) }
    var discardForSignOut by rememberSaveable { mutableStateOf(false) }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    val signOutOpener = remember { FocusRequester() }
    val signOutFocus = rememberModalFocusOwner()
    signOutFocus.RestoreWhenClosed(discardForSignOut || confirmSignOut || signingOut)
    // NV-06: where to go once unsaved edits are discarded; null means the usual Back.
    var leaveAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val backOpener = remember { FocusRequester() }
    val discardFocus = rememberModalFocusOwner()
    discardFocus.RestoreWhenClosed(discard)
    val messages = com.piyushdoorwar.ahaarly.ui.components.LocalMessages.current
    val requestBack: () -> Unit = {
        if (action.busy) messages?.show(action.pending ?: com.piyushdoorwar.ahaarly.ui.components.WAIT_FOR_SAVE)
        else {
            val back = detailReturn
            if (back != null && section == ProfileSection.PERSONAL) {
                // CG-13: the same draft carries on back to Daily targets.
                detailReturn = null
                sectionKey = back
            } else if (dirty) {
                // The stable header is also the keyboard return target for system Back.
                discardFocus.capture(backOpener)
                discard = true
            } else if (section != null && fixedSection == null) sectionKey = null else onBack()
        }
    }
    // NV-06: leaving Profile by a tab asks first when there are unsaved edits, as Back does.
    LaunchedEffect(leaveRequest) {
        val leave = leaveRequest ?: return@LaunchedEffect
        onLeaveHandled()
        if (action.busy) return@LaunchedEffect
        if (dirty) {
            discardFocus.capture(backOpener)
            leaveAction = leave
            discard = true
        } else leave()
    }
    com.piyushdoorwar.ahaarly.ui.components.PageBackHandler(enabled = (dirty || action.busy || section != null) && !choosePhoto && !photoActions && !pickerPending && !discard) { requestBack() }
    val fieldColors = ahaarlyOutlinedFieldColors()
    // LK-76: a Profile subpage opens on the shared X axis, forward to the right.
    // NB-10: kept outside the fade, so the overview's row has focus again after its page closes.
    val pageReturn = com.piyushdoorwar.ahaarly.ui.components.rememberPageReturn()
    androidx.compose.runtime.CompositionLocalProvider(com.piyushdoorwar.ahaarly.ui.components.LocalPageReturn provides pageReturn) {
    ScreenFade(section, axis = { from, to -> if (from == null && to != null) 1 else if (from != null && to == null) -1 else null }) { section, _ ->
    val saveFooter: (@Composable () -> Unit)? = if (section == null) null else ({
        action.error?.let { Text(it, color = colors.warning,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        val feedback = if (action.busy) action.pending ?: "Please wait…" else blockReason
        feedback?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        PrimaryButton(
            onClick = {
                vm.saveProfile(name, draftAbout, fluids.trim().toIntOrNull(), steps.trim().toIntOrNull(), glassParsed) {
                    detailReturn = null
                    weightDraft = null; heightDraft = null
                    // PR-18: after Save a page returns to the overview with its edits committed;
                    // PR-19: Daily targets on the Dashboard tab returns to the Dashboard.
                    onSaved()
                    if (fixedSection == null) sectionKey = null else onBack()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = dirty && !action.busy && blockReason == null,
        ) { Text(if (action.busy && action.pending == "Saving your profile…") "Saving…" else "Save changes") }
    })
    SettingsPage(section?.title ?: "Profile", if (section == null) null else requestBack, groupSpacing = AhaarlySpacing.xl,
        footer = saveFooter, actions = {
        // NV-06: Settings opens from the gear on the right of the Profile header (overview only).
        if (section == null) HeaderIcon(AppIcons.settings, "Settings", Modifier.focusRequester(backOpener),
            enabled = !action.busy, onClick = openSettings)
    }) {
        if (updateNotice != null) item { updateNotice() }
        if (section == null) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                    ProfileAvatar(settings.profileName, photo, 84.dp)
                    if (photoSaving && action.busy) androidx.compose.material3.CircularProgressIndicator(
                        Modifier.size(92.dp).semantics { contentDescription = "Saving photo" },
                        color = colors.accent, strokeWidth = 2.dp, trackColor = androidx.compose.ui.graphics.Color.Transparent)
                    IconButton(onClick = { photoFocus.capture(photoOpener, backOpener); photoActions = true },
                        enabled = !action.busy && !pickerPending,
                        modifier = Modifier.align(Alignment.BottomEnd).size(48.dp).focusRequester(photoOpener)) {
                        Box(Modifier.size(32.dp).clip(CircleShape).background(colors.primary)
                            .border(2.dp, colors.background, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(painterResource(AppIcons.edit), "Change photo", Modifier.size(16.dp), tint = colors.onPrimary)
                        }
                    }
                }
                CompactInfoGroup(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(settings.profileName.ifBlank { "Add your name" }, style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center)
                    SelectionContainer {
                        Text(email, color = colors.muted, style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center)
                    }
                }
            }
        }
            item {
                val sums = profileSummaries(birthYear, sex, goal, calories, protein, fluids, steps, foodPreferences,
                    automatic = automatic, automaticKcal = settings.automaticGoalFor(today)?.calories,
                    automaticProtein = automatic, automaticGrams = settings.automaticProteinFor(today)?.grams)
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                    AppNavigationRow(ProfileSection.PERSONAL.title, { sectionKey = ProfileSection.PERSONAL.key }, sums.personal, icon = AppIcons.person)
                    AppNavigationRow(ProfileSection.TARGETS.title, { sectionKey = ProfileSection.TARGETS.key }, sums.targets, icon = AppIcons.dashboard)
                    AppNavigationRow(ProfileSection.FOOD.title, { sectionKey = ProfileSection.FOOD.key }, sums.food, icon = AppIcons.mealUnknown)
                }
            }
            // PR-21: sign out is a plain action on the overview only.
            item {
                TextButton(
                    enabled = !action.busy && !signingOut && !accountActionBusy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRequester(signOutOpener),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.danger, disabledContentColor = colors.muted),
                    onClick = {
                        signOutFocus.capture(signOutOpener)
                        if (dirty) {
                            discardForSignOut = true
                            discard = true
                        } else confirmSignOut = true
                    },
                ) { Text(if (signingOut) "Signing out..." else "Sign out") }
            }
        }
        if (section == ProfileSection.PERSONAL) {
        item {
            ProfileFormSection("Personal information") {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") },
                    singleLine = true, enabled = !action.busy, colors = fieldColors,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                Text("Optional details stay on this phone until sent with a food chat to Claude to personalize estimates and suggestions.",
                    color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                ProfilePair(
                    first = {
                        OutlinedTextField(birthYear, { birthYear = it }, Modifier.fillMaxWidth(),
                            label = { Text("Birth year") }, placeholder = { Text("Optional") }, singleLine = true,
                            keyboardOptions = numbers, isError = yearInvalid, enabled = !action.busy, colors = fieldColors,
                            supportingText = if (yearInvalid) ({ Text("Enter a year between 1900 and $thisYear") }) else null)
                    },
                    second = {
                        SelectField("Sex", sex, listOf(null to "Optional") + AboutMe.SEXES.map {
                            it to it.replaceFirstChar(Char::uppercase)
                        }, enabled = !action.busy) { sex = it }
                    },
                )
                // CG-16a, CG-23..CG-27: optional weight and height, shown from Health Connect when it has them.
                BodyMeasureFields(
                    vm = vm, readings = bodyReadings, enabled = !action.busy, automatic = automatic,
                    weight = BodyInput(weightDraft, savedWeight, weightReason) { weightDraft = it },
                    height = BodyInput(heightDraft, savedHeight, heightReason) { heightDraft = it },
                )
                SelectField("Goal", goal, listOf(null to "Optional") + AboutMe.GOALS.map { (key, label) ->
                    key to label.replaceFirstChar(Char::uppercase)
                }, enabled = !action.busy) { goal = it }
                // PT-01: one optional question; tapping the selected answer clears it.
                Text("Strength training", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    ProteinGoal.STRENGTH.forEach { (key, label) ->
                        AhaarlyFilterChip(selected = strength == key, onClick = { strength = key.takeUnless { it == strength } },
                            enabled = !action.busy, modifier = Modifier.heightIn(min = 48.dp), label = { ChipLabel(label) })
                    }
                }
                Text(ProteinGoal.STRENGTH_HELPER, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        }
        if (section == ProfileSection.TARGETS) {
            item {
                ProfileFormSection("Daily targets") {
                    // CG-11, PT-12: one Automatic or Fixed choice for calories and protein.
                    CalorieModeControl(mode, enabled = !action.busy, name = "Calories and protein") { chosen ->
                        if (chosen == mode) return@CalorieModeControl
                        if (chosen == CalorieGoal.FIXED) {
                            // CG-12, PT-13: the last Fixed number, else today's automatic value, else empty.
                            val todayGoal = settings.automaticGoalFor(today)?.calories
                                ?: (goalPreview as? GoalOutcome.Ready)?.goal?.calories
                            calories = CalorieGoal.fixedValueOnSwitch(calories.trim().toIntOrNull(), todayGoal)?.toString().orEmpty()
                            val todayGrams = settings.automaticProteinFor(today)?.grams
                                ?: (proteinPreview as? ProteinOutcome.Ready)?.target?.grams
                            protein = CalorieGoal.fixedValueOnSwitch(protein.trim().toIntOrNull(), todayGrams)?.toString().orEmpty()
                        } else {
                            calories = saved.calorieTarget?.toString().orEmpty()
                            protein = saved.proteinTarget?.toString().orEmpty()
                            // CG-17: one Health Connect request for the reads the goals use that are not granted.
                            if (healthAvailable && missingGoalPermissions.isNotEmpty()) goalPermissionLauncher.launch(missingGoalPermissions)
                        }
                        modeDraft = chosen
                    }
                    if (automatic) {
                        Text("Calories per day", style = MaterialTheme.typography.titleSmall)
                        AutomaticGoalSection(goalPreview, enabled = !action.busy,
                            missingPermissions = healthAvailable && missingGoalPermissions.isNotEmpty(),
                            onAddDetail = {
                                if (!action.busy) {
                                    detailReturn = ProfileSection.TARGETS.key
                                    sectionKey = ProfileSection.PERSONAL.key
                                }
                            },
                            onConnect = { goalPermissionLauncher.launch(missingGoalPermissions) })
                        Text("Protein per day", style = MaterialTheme.typography.titleSmall)
                        AutomaticProteinSection(proteinPreview, strengthAnswered = strength != null, enabled = !action.busy,
                            onAddDetail = {
                                if (!action.busy) {
                                    detailReturn = ProfileSection.TARGETS.key
                                    sectionKey = ProfileSection.PERSONAL.key
                                }
                            })
                    } else {
                        OutlinedTextField(calories, { calories = it }, Modifier.fillMaxWidth(), label = { Text("Calories per day") },
                            singleLine = true, keyboardOptions = numbers, isError = caloriesInvalid, enabled = !action.busy,
                            colors = fieldColors, suffix = { Text("kcal") },
                            supportingText = if (caloriesInvalid) ({ Text(CALORIES_TARGET_ERROR) }) else null)
                        CalorieGoal.lowFixedNote(calories, sex)?.let { SettingsInfoNote(it) }
                        OutlinedTextField(protein, { protein = it }, Modifier.fillMaxWidth(), label = { Text("Protein per day") },
                            singleLine = true, keyboardOptions = numbers, isError = proteinInvalid, enabled = !action.busy,
                            colors = fieldColors, suffix = { Text("g") },
                            supportingText = if (proteinInvalid) ({ Text(PROTEIN_TARGET_ERROR) }) else null)
                    }
                    OutlinedTextField(fluids, { fluids = it }, Modifier.fillMaxWidth(), label = { Text("Fluids per day") },
                        singleLine = true, keyboardOptions = numbers, isError = fluidsInvalid, enabled = !action.busy,
                        colors = fieldColors, suffix = { Text("mL") },
                        supportingText = if (fluidsInvalid) ({ Text(FLUIDS_TARGET_ERROR) }) else null)
                    OutlinedTextField(steps, { steps = it }, Modifier.fillMaxWidth(), label = { Text("Steps per day") },
                        singleLine = true, keyboardOptions = numbers.copy(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        isError = stepsInvalid, enabled = !action.busy, colors = fieldColors,
                        supportingText = if (stepsInvalid) ({ Text(STEPS_TARGET_ERROR) }) else null)
                    // PR-17 / ST-20: glass size for quick drink entries, saved with the other targets.
                    Text("Glass size for quick drink entries", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        listOf(200.0, 250.0, 300.0).forEach { size ->
                            AhaarlyFilterChip(selected = glassParsed == size, onClick = { glass = glassText(size) }, enabled = !action.busy,
                                label = { ChipLabel("${size.toInt()} mL") })
                        }
                    }
                    OutlinedTextField(glass, { glass = it }, Modifier.fillMaxWidth(), label = { Text("Glass size") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = glassIssue != null, enabled = !action.busy, colors = fieldColors, suffix = { Text("mL") },
                        supportingText = glassIssue?.let { { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) } })
                }
            }
            // DH-28 / PR-17: Water reminders follow Glass size; they save at once, outside this page's draft.
            item {
                Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    WaterReminderSection(vm, settings)
                }
            }
        }
        if (section == ProfileSection.FOOD) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                FoodPreferencesFields(foodPreferences, enabled = !action.busy, showTitle = false, onChange = { foodPreferences = it })
                OutlinedTextField(notes, { notes = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Anything else") },
                    placeholder = { Text("Usual meal times, preferred portion sizes…") }, minLines = 3, enabled = !action.busy,
                    colors = fieldColors,
                    supportingText = { Text("${notes.length}/300") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            }
        }
        }
    }
    }
    }
    if (discard) ProfileDiscardDialog(
        onKeepEditing = { discard = false; discardForSignOut = false; leaveAction = null },
        onDiscard = {
            discard = false
            if (discardForSignOut) {
                resetDrafts()
                confirmSignOut = true
                discardForSignOut = false
            } else {
                val leave = leaveAction ?: { sectionKey = null }.takeIf { section != null && fixedSection == null } ?: onBack
                leaveAction = null
                resetDrafts()
                leave()
            }
        },
    )
    if (confirmSignOut && !accountActionBusy && !signingOut) SignOutDialog(
        onConfirm = { confirmSignOut = false; onSignOut() },
        onCancel = { confirmSignOut = false },
    )
    if (photoActions) ProfilePhotoActions(
        hasPhoto = photo != null, busy = action.busy,
        onClose = { photoActions = false },
        onChoose = { photoActions = false; choosePhoto = true },
        onRemove = { photoActions = false; photoSaving = true; vm.replaceProfilePhoto(null) },
    )
    if (choosePhoto) PhotoSelectionSheet(
        onClose = { choosePhoto = false },
        onChoose = {
            pickerPending = true
            choosePhoto = false
            try {
                picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
            } catch (error: Exception) {
                pickerPending = false
                throw error
            }
        },
        single = true,
    )
}

/** PR-15 / LK-21: the shared sheet provides safe Close entry and dismissal. */
@Composable
internal fun ProfilePhotoActions(
    hasPhoto: Boolean, busy: Boolean, onClose: () -> Unit, onChoose: () -> Unit, onRemove: () -> Unit,
) {
    ActionSheet(onDismiss = onClose, title = "Profile photo") {
        ActionSheetRow(if (hasPhoto) "Replace photo" else "Change photo", icon = AppIcons.edit,
            enabled = !busy, onClick = onChoose)
        if (hasPhoto) ActionSheetRow("Remove photo", icon = AppIcons.delete, danger = true,
            enabled = !busy, onClick = onRemove)
    }
}

/** PR-14 / LK-21: keyboard focus starts on the non-destructive choice. */
@Composable
internal fun ProfileDiscardDialog(onKeepEditing: () -> Unit, onDiscard: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text("Discard changes?") },
        text = { Text("Your unsaved profile edits will be lost.") },
        confirmButton = { TextButton(onClick = onDiscard) { Text("Discard", color = colors.danger) } },
        dismissButton = {
            TextButton(onClick = onKeepEditing,
                modifier = Modifier.focusRequester(rememberModalEntryFocus())) { Text("Keep editing") }
        },
    )
}

@Composable
private fun ProfileFormSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
internal fun ProfilePair(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 360.dp && LocalDensity.current.fontScale <= 1.1f) {
            Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                Box(Modifier.weight(1f)) { first() }
                Box(Modifier.weight(1f)) { second() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                first()
                second()
            }
        }
    }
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
    // LK-78: a photo chosen while the screen is open fades and scales in from 0.9 over the initials.
    val shownFirst = remember { photo?.path }
    val motion = com.piyushdoorwar.ahaarly.ui.components.appMotionEnabled()
    val reveal = remember(photo?.path) {
        androidx.compose.animation.core.Animatable(if (photo != null && photo.path != shownFirst && motion) 0f else 1f)
    }
    LaunchedEffect(bitmap) {
        if (bitmap != null && reveal.value < 1f) reveal.animateTo(1f, com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.enter(
            com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.CARD))
    }
    Box(Modifier.size(size).clip(CircleShape).background(colors.primaryTint), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image == null || reveal.value < 1f) when {
            initials.isNotEmpty() -> Text(
                initials,
                style = if (size >= 84.dp) MaterialTheme.typography.headlineSmall.copy(fontSize = AhaarlyTextTokens.avatarLarge)
                    else MaterialTheme.typography.titleMedium.copy(fontSize = AhaarlyTextTokens.avatarCompact),
                color = colors.accent,
            )
            else -> Icon(painterResource(AppIcons.person), contentDescription = null,
                modifier = Modifier.size(if (size >= 84.dp) 36.dp else 22.dp), tint = colors.accent)
        }
        if (image != null) Image(image, contentDescription = null, Modifier.size(size).graphicsLayer {
            alpha = reveal.value
            val scale = profilePhotoScale(reveal.value)
            scaleX = scale
            scaleY = scale
        }, contentScale = ContentScale.Crop)
    }
}

/** LK-78: the photo grows from 0.9 to full size as it fades in. */
internal fun profilePhotoScale(progress: Float): Float = 0.9f + 0.1f * progress.coerceIn(0f, 1f)
