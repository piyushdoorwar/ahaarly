package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.data.db.MealPlanProjection
import com.piyushdoorwar.ahaarly.data.db.PlanMealLink
import com.piyushdoorwar.ahaarly.data.db.StoredMealPlan
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun MealPlanCard(stored: StoredMealPlan, projection: MealPlanProjection, today: LocalDate,
    action: ChatAction, discarded: Boolean, onDiscard: () -> Unit, onLog: (Int) -> Unit) {
    val colors = LocalAhaarlyColors.current
    val plan = stored.plan
    val targeted = action.planActionId == stored.id
    val active = !discarded && projection.active(plan.foodDate.orEmpty())?.id == stored.id
    val date = runCatching { LocalDate.parse(plan.foodDate) }.getOrNull()
    val replaced = stored.replacedBy != null || projection.active(plan.foodDate.orEmpty())?.id?.let { it != stored.id } == true
    Surface(modifier = Modifier.fillMaxWidth(), color = colors.surface, shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.border)) {
        Column(Modifier.padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
            Text("Meal plan · " + (date?.format(DateTimeFormatter.ofPattern("EEE, d MMM")) ?: plan.foodDate.orEmpty()),
                style = MaterialTheme.typography.titleMedium)
            Text(if (discarded) "Discarded" else if (replaced) "Replaced" else if (plan.scope == "rest_of_day") "Rest of today" else "Full day",
                color = colors.muted, style = MaterialTheme.typography.labelMedium)
            plan.meals.forEachIndexed { index, meal ->
                HorizontalDivider(color = colors.border)
                Text(meal.slot.replaceFirstChar(Char::uppercase), color = colors.accent, style = MaterialTheme.typography.labelMedium)
                Text(meal.title, style = MaterialTheme.typography.titleMedium)
                meal.items.forEach { item -> Text("${item.name} · ${item.portion}", style = MaterialTheme.typography.bodyMedium) }
                val state = projection.state(PlanMealLink(stored.id, index))
                val summary = "${displayAmount(meal.items.sumOf { it.calories }, "kcal")} kcal · ${displayAmount(meal.items.sumOf { it.protein }, "g")} g protein"
                val feedback = mealPlanActionFeedback(state, active, date == today, action.busy,
                    targeted && action.planMealIndex == index)
                MealPlanActionRow(summary, meal.title, feedback) { onLog(index) }
            }
            HorizontalDivider(color = colors.border)
            Text(if (plan.scope == "rest_of_day") "Day total (logged + planned)" else "Day total",
                style = MaterialTheme.typography.titleMedium)
            val energy = displayAmount(stored.dayCalories, "kcal")
            val protein = stored.dayProtein?.let { displayAmount(it, "g") }
            Text("$energy kcal" + (stored.targets.calories?.let { " / $it target" } ?: ""))
            Text(if (protein == null) "Protein total unknown · planned ${displayAmount(plan.protein, "g")} g"
                else "$protein g protein" + (stored.targets.protein?.let { " / $it target" } ?: ""))
            if (plan.note.isNotBlank()) Text(plan.note, style = MaterialTheme.typography.bodyMedium)
            Text("Estimates, not medical advice. Check ingredients, allergens and dietary suitability.",
                color = colors.muted, style = MaterialTheme.typography.bodySmall)
            if (active) {
                HorizontalDivider(color = colors.border)
                Text("Nothing is logged until you confirm a meal. Ask in chat to revise this plan.",
                    color = colors.muted, style = MaterialTheme.typography.bodySmall)
                if (action.busy) Text(
                    if (targeted) "Wait for this meal-plan action to finish." else "Wait for the current chat action to finish.",
                    color = colors.muted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                TextButton(enabled = !action.busy, onClick = onDiscard, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (action.busy && targeted && action.planMealIndex == null) "Discarding plan…" else "Discard plan",
                        color = colors.muted)
                }
                if (targeted && !action.busy) action.error?.let {
                    Text(it, color = colors.warning, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            } else if (discarded) {
                Text("Kept in chat for reference. Previously logged meals and separate reviews are unchanged.",
                    color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}


/** LK-22/40: keep the action identifiable and reachable when a two-column row is too narrow. */
@Composable
internal fun MealPlanActionRow(summary: String, mealTitle: String, feedback: MealPlanActionFeedback, onLog: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 260.dp || fontScale >= 1.3f
        val summaryText: @Composable (Modifier) -> Unit = { modifier ->
            Text(summary, modifier = modifier, color = colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        val actionContent: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterEnd) {
                when (feedback) {
                    MealPlanActionFeedback.AVAILABLE, MealPlanActionFeedback.BLOCKED ->
                        TextButton(enabled = feedback == MealPlanActionFeedback.AVAILABLE, onClick = onLog,
                            modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp)
                                .semantics { contentDescription = "Log this: $mealTitle" }) { Text("Log this") }
                    MealPlanActionFeedback.PREPARING, MealPlanActionFeedback.PENDING, MealPlanActionFeedback.LOGGED ->
                        Text(feedback.label, color = if (feedback == MealPlanActionFeedback.LOGGED) colors.accent else colors.muted,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    MealPlanActionFeedback.HIDDEN -> Unit
                }
            }
        }
        if (stacked) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                summaryText(Modifier.fillMaxWidth())
                actionContent(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                summaryText(Modifier.weight(1f))
                actionContent(Modifier.weight(1f))
            }
        }
    }
}

/** LK-20/24/26: terminal copy comes from the persisted offer, never from a tap. */
internal data class AvoidedFoodFeedback(val title: String, val open: Boolean, val enabled: Boolean,
    val pending: Boolean, val detail: String?, val failed: Boolean)

internal fun avoidedFoodFeedback(name: String, state: String, busy: Boolean, targeted: Boolean,
    dismissing: Boolean, error: String?): AvoidedFoodFeedback {
    val open = state in setOf("ready", "offered")
    val pending = busy && targeted && (open || state == "confirming_preference")
    val title = when {
        state == "confirmed" -> "Added $name to foods you avoid"
        state == "dismissed" -> "Not added"
        state == "confirming_preference" && !pending -> "Preference save not confirmed"
        else -> "Add \"$name\" to foods you avoid?"
    }
    val detail = when {
        pending -> if (dismissing) "Dismissing…" else "Saving preference…"
        state == "confirming_preference" -> "Check Foods I avoid in Profile before trying again."
        open && busy -> "Wait for the current action to finish."
        open -> error
        else -> null
    }
    return AvoidedFoodFeedback(title, open || pending, open && !busy, pending, detail,
        !pending && !busy && open && error != null)
}

@Composable
internal fun AvoidedFoodCard(details: ActionDetails, state: String, action: ChatAction, id: String,
    onAdd: () -> Unit, onDismiss: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    val targeted = action.preferenceActionId == id
    val f = avoidedFoodFeedback(details.text.orEmpty(), state, action.busy, targeted,
        targeted && action.preferenceDismissing, action.error.takeIf { targeted })
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface,
        border = BorderStroke(1.dp, colors.border)) {
        Column(Modifier.padding(AhaarlySpacing.m), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
            Text(f.title, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (f.open) {
                Text("This changes only your dislikes in Profile, not allergies.", color = colors.muted,
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                    TextButton(enabled = f.enabled, onClick = onAdd) { Text("Add") }
                    TextButton(enabled = f.enabled, onClick = onDismiss) { Text("Not now") }
                }
            }
            f.detail?.let { Text(it, color = if (f.failed) colors.warning else colors.muted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        }
    }
}
