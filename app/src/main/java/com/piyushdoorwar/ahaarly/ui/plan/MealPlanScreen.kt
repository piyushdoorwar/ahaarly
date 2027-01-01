package com.piyushdoorwar.ahaarly.ui.plan

import com.piyushdoorwar.ahaarly.ui.components.AskDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.ui.graphics.Color
import com.piyushdoorwar.ahaarly.ui.day.DictationControls
import com.piyushdoorwar.ahaarly.ui.day.DictationStatus
import com.piyushdoorwar.ahaarly.ui.day.DictationStatusLine
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import com.piyushdoorwar.ahaarly.core.plan.PlanGlance
import com.piyushdoorwar.ahaarly.ui.components.ActionSheet
import com.piyushdoorwar.ahaarly.ui.components.ActionSheetRow
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.plan.MealSlots
import com.piyushdoorwar.ahaarly.data.db.PlanMealState
import com.piyushdoorwar.ahaarly.ui.components.ChipLabel
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.TooltipIconButton
import com.piyushdoorwar.ahaarly.ui.settings.SettingsPage
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.util.Locale

private fun kcal(value: Double) = String.format(Locale.US, "%,d", Math.round(value))

/** MP-60..66, MP-74: a day summary, meal tabs with their calories, a fixed table and a small planner chat. */
@Composable
internal fun MealPlanScreen(vm: MealPlanViewModel, openToday: (PlanReviewTarget?) -> Boolean) {
    val plan by vm.plan.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val states by vm.slotStates.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val about = settings?.aboutMe
    val chosen = MealSlots.chosen(about?.foodPreferences?.mealSlots ?: PreferenceDefaults.slots)
    var picked by rememberSaveable { mutableStateOf(MealSlots.all.first()) }
    val slot = picked.takeIf { it in chosen } ?: chosen.first()
    var text by rememberSaveable { mutableStateOf("") }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var planOptions by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(ui.review) {
        ui.review?.let { if (openToday(it)) vm.noticeShown() }
    }
    val meal = plan.meal(slot)
    val state = states[slot] ?: PlanMealState.AVAILABLE
    val hasPlan = plan.hasPlan(chosen)
    val today = java.time.LocalDate.now()
    // MP-86: read again when the plan, Profile or a meal's state changes, and each time the tab opens.
    val planDay by vm.planDay.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(settings, states, plan.slots) { vm.refreshDay() }
    val fillGap = !ui.busy && planDay?.let { day ->
        com.piyushdoorwar.ahaarly.core.plan.PlanTargets.canFill(plan, chosen, plan.skippedFor(day.day.toString()), day.logged, day.targets)
    } == true
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val list = rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(plan.chat.size, ui.busy) {
        if (plan.chat.isNotEmpty()) list.animateScrollToItem(plan.chat.size)
    }

    SettingsPage("Meal plan", null, groupSpacing = AhaarlySpacing.s,
        // MP-74: Plan options sits in the page header, so the summary needs no heading.
        actions = {
            if (hasPlan) TooltipIconButton(AppIcons.more, "Plan options", tint = colors.muted, enabled = !ui.busy) { planOptions = true }
        },
        fixed = {
            // MP-74: the day at a glance.
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                if (hasPlan) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                    listOf(
                        PlanGlance.meter("Calories", plan.kcal(chosen), // CG-19
                            settings?.calorieTargetOn(com.piyushdoorwar.ahaarly.core.time.DayBoundary.dayOf(java.time.Instant.now(), java.time.ZoneId.systemDefault())), "kcal"),
                        PlanGlance.meter("Protein", plan.protein(chosen), settings?.proteinTargetOn(com.piyushdoorwar.ahaarly.core.time.DayBoundary.dayOf(java.time.Instant.now(), java.time.ZoneId.systemDefault())), "g"),
                    ).forEach { PlanMeter(it, Modifier.weight(1f)) }
                }
                Text(if (hasPlan) PlanGlance.dayMacros(plan, chosen) else "Estimates, not medical advice.",
                    style = MaterialTheme.typography.labelMedium, color = colors.muted)
            }
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                chosen.forEach { id ->
                    PlanTab(MealSlots.label(id), PlanGlance.slotCalories(plan, id), states[id] ?: PlanMealState.AVAILABLE,
                        selected = id == slot, modifier = Modifier.weight(1f)) { picked = id }
                }
            }
            // MP-64: a fixed height, so a change never moves the chat below it.
            val shape = MaterialTheme.shapes.large
            Column(Modifier.fillMaxWidth().height(168.dp).background(colors.surface, shape).border(1.dp, colors.border, shape)
                .padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.m).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                // MP-88: the mark keeps its own space; a long title wraps in what is left.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(meal?.title ?: MealSlots.label(slot), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    if (slot in ui.updated) Text("Updated", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                }
                if (meal == null) {
                    Text("Nothing planned", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                } else {
                    meal.items.forEachIndexed { index, it ->
                        // MP-76: tap an item to edit its portion and amount, or remove it.
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .clickable(enabled = !ui.busy && !ui.adding, onClickLabel = "Edit ${it.name}") { editing = index },
                            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(it.name, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                                Text(it.portion, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                            }
                            Text("${kcal(it.calories)} kcal", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                color = colors.muted)
                        }
                    }
                    Text(PlanGlance.mealLine(meal.items), style = MaterialTheme.typography.labelMedium, color = colors.muted)
                }
            }
            // MP-65/66: no AI call; the state follows the linked rows.
            PrimaryButton(onClick = { vm.addToLog(slot) }, Modifier.fillMaxWidth(),
                enabled = meal != null && !ui.busy && !ui.adding && state == PlanMealState.AVAILABLE) {
                Text(if (ui.adding) "Adding to chat…" else when (state) {
                    PlanMealState.LOGGED -> "Logged"
                    PlanMealState.PENDING -> "Review pending in chat"
                    // MP-89: the button names the one meal it adds.
                    PlanMealState.AVAILABLE -> "Add ${MealSlots.label(slot).lowercase(Locale.ROOT)} to today's log"
                }, textAlign = TextAlign.Center)
            }
            if (state == PlanMealState.PENDING || ui.notice != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ui.notice ?: "Open today's chat to review and save.", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.labelMedium, color = colors.muted)
                if (ui.undoStop != null)
                    TextButton(onClick = vm::undoStop, enabled = !ui.busy && !ui.adding) { Text("Undo") }
                else if (ui.undoRemoval && plan.undo != null)
                    TextButton(onClick = { vm.undo() }, enabled = !ui.busy && !ui.adding) { Text("Undo") }
                else if (state == PlanMealState.PENDING || ui.review != null)
                    TextButton(onClick = { if (openToday(ui.review)) vm.noticeShown() }) { Text("Open chat") }
            }
        },
        footer = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                PlanGlance.prompts(plan, chosen, slot, today, fillGap).forEach {
                    AssistChip(onClick = { vm.ask(it) }, enabled = !ui.busy, label = { ChipLabel(it) })
                }
            }
            // MP-71: the same rounded composer as the food chat, text only.
            com.piyushdoorwar.ahaarly.ui.components.OfflineLine(Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.xs))
            PlannerComposer(text, com.piyushdoorwar.ahaarly.ui.components.limited(text, com.piyushdoorwar.ahaarly.core.text.TextLimit.PLANNER, lines = true) { text = it }, enabled = !ui.busy) { vm.ask(text); text = "" }
        }) {
        items(plan.chat.size, key = { "msg-$it" }) { index ->
            val message = plan.chat[index]
            val mine = message.role == "user"
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Text(message.text, Modifier.background(if (mine) colors.primaryTint else colors.surfaceRaised, MaterialTheme.shapes.large)
                        .padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.s),
                        style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                }
                // MP-81: for the reply's food day only.
                if (message.offerDay == today.toString()) message.offer.filter { it in chosen }.forEach { skipped ->
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        TextButton(onClick = { vm.justToday(skipped) }, Modifier.heightIn(min = 48.dp)) { Text("Just today") }
                        if (chosen.size > 1) TextButton(onClick = { vm.stopPlanning(skipped) },
                            Modifier.heightIn(min = 48.dp), enabled = !ui.busy && !ui.adding) {
                            Text("Stop planning ${MealSlots.label(skipped).lowercase(Locale.ROOT)}")
                        }
                    }
                }
            }
        }
        if (ui.busy) item(key = "busy") {
            Text("Updating your plan…", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
        ui.error?.let { error ->
            item(key = "error") {
                Column {
                    Text(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium, color = colors.warning)
                    if (!ui.busy) TextButton(onClick = vm::retry) { Text("Retry") }
                }
            }
        }
    }
    if (planOptions) ActionSheet(onDismiss = { planOptions = false }, title = "Plan options") {
        // MP-77: one level of undo, for Claude's changes and mine.
        if (plan.undo != null) ActionSheetRow("Undo last change", enabled = !ui.busy && !ui.adding) {
            planOptions = false; vm.undo()
        }
        ActionSheetRow("Clear plan", icon = AppIcons.delete, danger = true, enabled = !ui.busy) {
            planOptions = false; confirmClear = true
        }
    }
    val editIndex = editing
    val editMeal = meal
    val editItem = editMeal?.items?.getOrNull(editIndex ?: -1)
    if (editIndex != null && editItem != null) EditItemDialog(editItem,
        onDismiss = { editing = null },
        onRemove = { editing = null; vm.removeItem(slot, editIndex, editItem.name) },
        onSave = { portion, scale -> editing = null; vm.editItem(slot, editIndex, portion, scale) })
    else if (editIndex != null) editing = null
    if (confirmClear) AskDialog(onDismissRequest = { confirmClear = false },
        title = { Text("Clear your meal plan?") },
        text = { Text("This empties every meal in the plan. Food you already logged stays. It can't be undone.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearPlan() }) { Text("Clear plan", color = colors.danger) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep plan") } })
}

private object PreferenceDefaults {
    val slots = MealSlots.all.toSet()
}

/** MP-74: one day meter, a label and value over a thin accent bar that stays full past the target. */
@Composable
private fun PlanMeter(meter: PlanGlance.Meter, modifier: Modifier = Modifier) {
    val colors = LocalAhaarlyColors.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
        // On a narrow screen or at a large font the value moves under its label; neither word is split.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(meter.label, Modifier.padding(end = AhaarlySpacing.xs), style = MaterialTheme.typography.labelMedium, color = colors.muted)
            Text(meter.text, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = colors.ink)
        }
        meter.fill?.let { fill ->
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(colors.border)) {
                Box(Modifier.fillMaxWidth(fill).fillMaxHeight().clip(CircleShape).background(colors.accent))
            }
        }
    }
}

/** MP-74: an equal-width meal tab with its calories, Empty, or its logged or pending state. */
@Composable
private fun PlanTab(label: String, calories: String?, state: PlanMealState, selected: Boolean,
                    modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val detail = when {
        calories == null -> null
        state == PlanMealState.LOGGED -> "Logged"
        state == PlanMealState.PENDING -> "Pending"
        else -> calories
    }
    val spoken = listOfNotNull(label, calories ?: "empty",
        when (state) { PlanMealState.LOGGED -> "logged"; PlanMealState.PENDING -> "pending"; else -> null }.takeIf { calories != null })
        .joinToString(", ")
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier.heightIn(min = 52.dp).clip(shape)
            .background(if (selected) colors.primaryTint else colors.surface)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) colors.accent else colors.border, shape)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .clearAndSetSemantics { contentDescription = spoken; this.selected = selected; role = Role.Tab }
            .padding(horizontal = AhaarlySpacing.xxs, vertical = AhaarlySpacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = colors.ink, textAlign = TextAlign.Center)
        val done = calories != null && state != PlanMealState.AVAILABLE
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
            if (done && state == PlanMealState.LOGGED) Icon(painterResource(AppIcons.check), null, Modifier.size(14.dp), tint = colors.accent)
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = if (done) colors.accent else colors.muted, textAlign = TextAlign.Center)
        }
    }
}

/** MP-71: the food chat's rounded composer: Dictate and Send, and no + button. */
@Composable
private fun PlannerComposer(text: String, onText: (String) -> Unit, enabled: Boolean, onSend: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    var focused by remember { mutableStateOf(false) }
    val dictation = remember { DictationStatus() }
    val hasText = text.isNotBlank()
    val canSend = enabled && hasText && !dictation.listening
    DictationStatusLine(dictation, Modifier.fillMaxWidth().padding(horizontal = AhaarlySpacing.m))
    Surface(Modifier.fillMaxWidth(), color = colors.surface, shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(1.dp, if (focused) colors.accent else colors.border)) {
        Row(Modifier.fillMaxWidth().padding(AhaarlySpacing.xs), verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xxs)) {
            BasicTextField(
                value = text, onValueChange = onText, enabled = enabled,
                modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent), minLines = 1, maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                decorationBox = { edit ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.m)) {
                        if (text.isEmpty()) Text("Ask to plan or change a meal", color = colors.muted, style = MaterialTheme.typography.bodyLarge)
                        edit()
                    }
                },
            )
            DictationControls(enabled, dictation, onTranscript = { onText((text + " " + it).trim().take(600)) }) { canDictate, dictate ->
                // Empty: the mic is the round button. With text: a small mic beside Send, as in the food chat.
                if (hasText && !dictation.listening) IconButton(enabled = canDictate, onClick = dictate, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(AppIcons.voice), "Dictate", Modifier.size(22.dp), tint = colors.muted)
                }
                if (hasText || !dictation.listening) FilledIconButton(
                    onClick = { if (hasText) onSend() else dictate() },
                    enabled = if (hasText) canSend else canDictate,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = if (hasText) "Send" else "Dictate" },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (hasText) colors.primary else Color.Transparent,
                        contentColor = if (hasText) colors.onPrimary else colors.muted,
                        disabledContainerColor = if (hasText) colors.surfaceRaised else Color.Transparent,
                        disabledContentColor = colors.muted),
                ) { Icon(painterResource(if (hasText) AppIcons.send else AppIcons.voice), null, Modifier.size(24.dp)) }
            }
        }
    }
}
