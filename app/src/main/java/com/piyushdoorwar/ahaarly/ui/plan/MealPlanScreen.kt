package com.piyushdoorwar.ahaarly.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import com.piyushdoorwar.ahaarly.ui.components.AhaarlyFilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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

private val prompts = listOf("Plan my day", "Swap dinner for something lighter")

private fun kcal(value: Double) = String.format(Locale.US, "%,d", Math.round(value))

/** MP-60..66: a fixed plan table with slot tabs, and a small planner chat below it. */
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
    androidx.compose.runtime.LaunchedEffect(ui.review) {
        ui.review?.let { if (openToday(it)) vm.noticeShown() }
    }
    val meal = plan.meal(slot)
    val state = states[slot] ?: PlanMealState.AVAILABLE
    val list = rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(plan.chat.size, ui.busy) {
        if (plan.chat.isNotEmpty()) list.animateScrollToItem(plan.chat.size)
    }

    SettingsPage("Meal plan", null, groupSpacing = AhaarlySpacing.s,
        fixed = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                chosen.forEach { id ->
                    AhaarlyFilterChip(selected = id == slot, onClick = { picked = id }, label = { ChipLabel(MealSlots.label(id)) })
                }
            }
            // MP-64: a fixed height, so a change never moves the chat below it.
            val shape = MaterialTheme.shapes.large
            Column(Modifier.fillMaxWidth().height(160.dp).background(colors.surface, shape).border(1.dp, colors.border, shape)
                .padding(horizontal = AhaarlySpacing.l, vertical = AhaarlySpacing.m).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(meal?.title ?: MealSlots.label(slot), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = colors.ink)
                    if (slot in ui.updated) Text("Updated", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                }
                if (meal == null) {
                    Text("Nothing planned", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                    Text("Ask below to plan this meal.", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                } else {
                    meal.items.forEach {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
                            Text("${it.name} · ${it.portion}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                            Text("${kcal(it.calories)} kcal", style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                        }
                    }
                    Text("${kcal(meal.items.sumOf { it.calories })} kcal · ${kcal(meal.items.sumOf { it.protein })} g protein",
                        style = MaterialTheme.typography.labelMedium, color = colors.muted)
                }
            }
            val dayKcal = plan.kcal(chosen)
            Text(
                if (dayKcal > 0) "Planned today: ${kcal(dayKcal)}" + (about?.calorieTarget?.let { " of $it" } ?: "") + " kcal · " +
                    "${kcal(plan.protein(chosen))}" + (about?.proteinTarget?.let { " of $it" } ?: "") + " g protein. Estimates, not medical advice."
                else "Estimates, not medical advice.",
                style = MaterialTheme.typography.labelMedium, color = colors.muted)
            // MP-65/66: no AI call; the state follows the linked rows.
            PrimaryButton(onClick = { vm.addToLog(slot) }, Modifier.fillMaxWidth(),
                enabled = meal != null && !ui.busy && !ui.adding && state == PlanMealState.AVAILABLE) {
                Text(if (ui.adding) "Adding to chat…" else when (state) {
                    PlanMealState.LOGGED -> "Logged"
                    PlanMealState.PENDING -> "Review pending in chat"
                    PlanMealState.AVAILABLE -> "Add to today's log"
                })
            }
            if (state == PlanMealState.PENDING || ui.notice != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ui.notice ?: "Open today's chat to review and save.", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.labelMedium, color = colors.muted)
                if (state == PlanMealState.PENDING || ui.review != null)
                    TextButton(onClick = { if (openToday(ui.review)) vm.noticeShown() }) { Text("Open chat") }
            }
        },
        footer = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                prompts.forEach { AssistChip(onClick = { vm.ask(it) }, enabled = !ui.busy, label = { ChipLabel(it) }) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                OutlinedTextField(text, { text = it.take(600) }, Modifier.weight(1f), enabled = !ui.busy,
                    placeholder = { Text("Ask to plan or change a meal") }, maxLines = 3)
                TooltipIconButton(AppIcons.send, "Send", enabled = !ui.busy && text.isNotBlank()) {
                    vm.ask(text); text = ""
                }
            }
        }) {
        item(key = "intro") {
            if (plan.chat.isEmpty()) Text("Ask Claude to plan your meals. Only the table above changes.",
                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
        items(plan.chat.size, key = { "msg-$it" }) { index ->
            val message = plan.chat[index]
            val mine = message.role == "user"
            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                Text(message.text, Modifier.background(if (mine) colors.primaryTint else colors.surfaceRaised, MaterialTheme.shapes.large)
                    .padding(horizontal = AhaarlySpacing.m, vertical = AhaarlySpacing.s),
                    style = MaterialTheme.typography.bodyMedium, color = colors.ink)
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
        if (plan.hasPlan(chosen)) item(key = "clear") {
            TextButton(onClick = { confirmClear = true }, enabled = !ui.busy) { Text("Clear plan") }
        }
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false },
        title = { Text("Clear your meal plan?") },
        text = { Text("This empties every meal in the plan. Food you already logged stays.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearPlan() }) { Text("Clear plan") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep plan") } })
}

private object PreferenceDefaults {
    val slots = MealSlots.all.toSet()
}
