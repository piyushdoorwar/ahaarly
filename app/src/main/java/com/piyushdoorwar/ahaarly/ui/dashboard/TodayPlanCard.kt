package com.piyushdoorwar.ahaarly.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.data.db.MealPlanProjection
import com.piyushdoorwar.ahaarly.data.db.PlanMealLink
import com.piyushdoorwar.ahaarly.data.db.PlanMealState
import com.piyushdoorwar.ahaarly.data.db.StoredMealPlan
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
internal fun TodayPlanCard(plan: StoredMealPlan, projection: MealPlanProjection, target: Int?,
    open: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    DashboardCard("Today's plan", AppIcons.mealUnknown, summary = true) {
        val states = plan.plan.meals.indices.map { index -> projection.state(PlanMealLink(plan.id, index)) }
        val logged = states.count { it == PlanMealState.LOGGED }
        val scope = if (plan.plan.scope == "rest_of_day") "Rest of today" else "Full day"
        DashboardNote("$scope · $logged of ${states.size} meals logged")
        val nextIndex = states.indexOfFirst { it != PlanMealState.LOGGED }
        if (nextIndex >= 0) {
            val meal = plan.plan.meals[nextIndex]
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                DashboardNote("Next meal")
                Text(meal.title, style = MaterialTheme.typography.titleMedium)
                DashboardNote(meal.slot.replaceFirstChar(Char::uppercase) + " · " +
                    displayAmount(meal.items.sumOf { it.calories }, "kcal") + " kcal")
                if (states[nextIndex] == PlanMealState.PENDING) DashboardNote("Review pending")
            }
        } else {
            Text("All planned meals logged", color = colors.accent, style = MaterialTheme.typography.titleSmall)
        }
        val label = if (plan.plan.scope == "rest_of_day") "Day total (logged at planning + planned)" else "Planned total"
        DashboardNote("$label: " + displayAmount(plan.dayCalories, "kcal") + " kcal" +
            (target?.let { " · Target $it kcal" } ?: ""))
        TextButton(onClick = open, modifier = Modifier.fillMaxWidth()) { Text("Open in chat") }
    }
}
