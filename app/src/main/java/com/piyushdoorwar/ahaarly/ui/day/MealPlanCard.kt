package com.piyushdoorwar.ahaarly.ui.day

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.data.db.MealPlanProjection
import com.piyushdoorwar.ahaarly.data.db.PlanMealLink
import com.piyushdoorwar.ahaarly.data.db.PlanMealState
import com.piyushdoorwar.ahaarly.data.db.StoredMealPlan
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun MealPlanCard(stored: StoredMealPlan, projection: MealPlanProjection, today: LocalDate,
    enabled: Boolean, discarded: Boolean, onDiscard: () -> Unit, onLog: (Int) -> Unit) {
    val colors = LocalAhaarlyColors.current
    val plan = stored.plan
    val active = !discarded && projection.active(plan.foodDate.orEmpty())?.id == stored.id
    val date = runCatching { LocalDate.parse(plan.foodDate) }.getOrNull()
    val replaced = stored.replacedBy != null || projection.active(plan.foodDate.orEmpty())?.id?.let { it != stored.id } == true
    Surface(modifier = Modifier.fillMaxWidth(), color = colors.surface, shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.border)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${displayAmount(meal.items.sumOf { it.calories }, "kcal")} kcal · ${displayAmount(meal.items.sumOf { it.protein }, "g")} g protein",
                        modifier = Modifier.weight(1f), color = colors.muted, style = MaterialTheme.typography.bodySmall)
                    when {
                        state == PlanMealState.LOGGED -> Text("Logged", color = colors.accent)
                        state == PlanMealState.PENDING -> Text("Review pending", color = colors.muted)
                        active && date == today -> TextButton(enabled = enabled, onClick = { onLog(index) }) { Text("Log this") }
                    }
                }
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
                TextButton(enabled = enabled, onClick = onDiscard) { Text("Discard plan", color = colors.muted) }
            } else if (discarded) {
                Text("Kept in chat for reference. Previously logged meals and separate reviews are unchanged.",
                    color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun AvoidedFoodCard(details: ActionDetails, state: String, enabled: Boolean,
    onAdd: () -> Unit, onDismiss: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.surface,
        border = BorderStroke(1.dp, colors.border)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val name = details.text.orEmpty()
            Text(when (state) {
                "confirmed" -> "Added $name to foods you avoid"
                "dismissed" -> "Not added"
                "confirming_preference" -> "Check Foods I avoid in Profile if saving was interrupted"
                else -> "Add \"$name\" to foods you avoid?"
            }, style = MaterialTheme.typography.titleMedium)
            if (state in setOf("ready", "offered")) {
                Text("This changes only your dislikes in Profile, not allergies.", color = colors.muted,
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = enabled, onClick = onAdd) { Text("Add") }
                    TextButton(enabled = enabled, onClick = onDismiss) { Text("Not now") }
                }
            }
        }
    }
}
