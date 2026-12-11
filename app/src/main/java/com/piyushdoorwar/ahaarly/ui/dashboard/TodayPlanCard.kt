package com.piyushdoorwar.ahaarly.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    DashboardCard("Today's plan", AppIcons.mealUnknown) {
        DashboardNote(if (plan.plan.scope == "rest_of_day") "Rest of today" else "Full day")
        plan.plan.meals.forEachIndexed { index, meal ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    DashboardNote(meal.slot.replaceFirstChar(Char::uppercase))
                    Text(meal.title, style = MaterialTheme.typography.titleSmall)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${displayAmount(meal.items.sumOf { it.calories }, "kcal")} kcal")
                    when (projection.state(PlanMealLink(plan.id, index))) {
                        PlanMealState.LOGGED -> Text("Logged", color = colors.accent, style = MaterialTheme.typography.labelMedium)
                        PlanMealState.PENDING -> DashboardNote("Review pending")
                        PlanMealState.AVAILABLE -> Unit
                    }
                }
            }
        }
        val label = if (plan.plan.scope == "rest_of_day") "Day total (logged at planning + planned)" else "Planned total"
        DashboardNote(label)
        Text(displayAmount(plan.dayCalories, "kcal") + " kcal" + (target?.let { " / $it target" } ?: ""),
            style = MaterialTheme.typography.titleMedium)
        DashboardOutlineAction(AppIcons.chat, "Open in chat", onClick = open)
    }
}
