package com.piyushdoorwar.ahaarly.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.data.db.MEAL_PLAN
import com.piyushdoorwar.ahaarly.data.db.MealPlanProjection
import com.piyushdoorwar.ahaarly.data.db.StoredMealPlan
import com.piyushdoorwar.ahaarly.data.db.storedMealPlan
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.day.DayViewModel
import com.piyushdoorwar.ahaarly.ui.day.foodLogDayLabel
import com.piyushdoorwar.ahaarly.ui.settings.SettingsPage
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import java.time.LocalDate

/** NV-07: the meal plans still shown in my conversations, newest food day first. */
internal fun listedMealPlans(projection: MealPlanProjection): List<StoredMealPlan> =
    projection.actions.asSequence()
        .filter { it.type == MEAL_PLAN && it.state == "shown" }
        .mapNotNull { it.storedMealPlan() }
        .filter { it.replacedBy == null }
        .sortedWith(compareByDescending<StoredMealPlan> { it.plan.foodDate }.thenByDescending { it.createdAt })
        .toList()

/** NV-07: a placeholder tab. Planning itself happens in chat (spec 25). */
@Composable
internal fun MealPlanScreen(vm: DayViewModel, planInChat: () -> Unit, openPlan: (chatId: String, messageId: String) -> Unit) {
    val projection by vm.mealPlans.collectAsStateWithLifecycle()
    val conversations by vm.conversations.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val plans = remember(projection) { projection?.let(::listedMealPlans).orEmpty() }
    val titles = remember(conversations) { conversations.associate { it.id to it.title } }
    SettingsPage("Meal plan", null, groupSpacing = AhaarlySpacing.m) {
        item(key = "plan-in-chat") {
            PrimaryButton(onClick = planInChat, modifier = Modifier.fillMaxWidth()) { Text("Plan in chat") }
        }
        if (plans.isEmpty()) item(key = "empty") {
            Column(Modifier.fillMaxWidth().padding(vertical = AhaarlySpacing.xxl),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Text("No meal plans yet.", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                    color = colors.ink, textAlign = TextAlign.Center)
                Text("Ask in chat to plan today's meals. The plan is listed here.", style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted, textAlign = TextAlign.Center)
            }
        }
        items(plans, key = { it.id }) { stored ->
            val shape = MaterialTheme.shapes.large
            val day = stored.plan.foodDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            Column(Modifier.fillMaxWidth().background(colors.surface, shape).border(1.dp, colors.border, shape)
                .padding(start = AhaarlySpacing.l, end = AhaarlySpacing.s, top = AhaarlySpacing.l, bottom = AhaarlySpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs)) {
                Text(day?.let { foodLogDayLabel(it, today) } ?: stored.plan.foodDate.orEmpty(),
                    Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                titles[stored.chatId]?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                }
                Text(stored.plan.meals.joinToString(" · ") { it.title }.ifEmpty { "No meals" },
                    Modifier.padding(end = AhaarlySpacing.s), style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                TextButton(onClick = { openPlan(stored.chatId, stored.id) }, Modifier.align(Alignment.End)) {
                    Text("Open in chat")
                }
            }
        }
    }
}
