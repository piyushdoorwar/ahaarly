package com.piyushdoorwar.ahaarly.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.core.plan.FixedMealPlan
import com.piyushdoorwar.ahaarly.core.plan.MealSlots
import com.piyushdoorwar.ahaarly.data.db.PlanMealState
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** MP-38/67: a read-only view of the fixed plan; planning and logging happen in the Meal plan tab. */
@Composable
internal fun TodayPlanCard(plan: FixedMealPlan, chosen: List<String>, states: Map<String, PlanMealState>,
    target: Int?, open: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    DashboardCard("Today's plan", AppIcons.mealUnknown, summary = true) {
        val planned = chosen.filter { plan.meal(it) != null }
        val logged = planned.count { states[it] == PlanMealState.LOGGED }
        DashboardNote("$logged of ${planned.size} meals logged")
        val next = planned.firstOrNull { states[it] != PlanMealState.LOGGED }
        if (next != null) {
            val meal = requireNotNull(plan.meal(next))
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                DashboardNote("Next meal")
                Text(meal.title, style = MaterialTheme.typography.titleMedium)
                DashboardNote(MealSlots.label(next) + " · " + displayAmount(meal.items.sumOf { it.calories }, "kcal") + " kcal")
                if (states[next] == PlanMealState.PENDING) DashboardNote("Review pending")
            }
        } else {
            Text("All planned meals logged", color = colors.accent, style = MaterialTheme.typography.titleSmall)
        }
        DashboardNote("Planned total: " + displayAmount(plan.kcal(chosen), "kcal") + " kcal" +
            (target?.let { " · Target $it kcal" } ?: ""))
        TextButton(onClick = open, modifier = Modifier.fillMaxWidth()) { Text("Open meal plan") }
    }
}
