package com.piyushdoorwar.ahaarly.core.plan

import com.piyushdoorwar.ahaarly.core.chat.MealPlan
import com.piyushdoorwar.ahaarly.core.chat.MealPlanning
import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import com.piyushdoorwar.ahaarly.core.chat.PlannedMeal
import com.piyushdoorwar.ahaarly.core.chat.SkillIssue
import com.piyushdoorwar.ahaarly.core.chat.SkillValidation
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** MP-61: the meals I plan, in table order. Stored IDs never change. */
internal object MealSlots {
    val all = listOf("breakfast", "lunch", "snack", "dinner")
    val labels = mapOf("breakfast" to "Breakfast", "lunch" to "Lunch", "snack" to "Snack", "dinner" to "Dinner")
    fun label(slot: String): String = labels[slot] ?: slot
    /** Chosen slots in table order; an empty or unknown-only choice falls back to every slot. */
    fun chosen(ids: Set<String>): List<String> = all.filter { it in ids }.ifEmpty { all }
}

@Serializable
internal data class PlannerMessage(val role: String, val text: String)

/** MP-63: the `propose_meal_plan` input for the planner chat; only the listed slots change. */
@Serializable
internal data class PlannerChange(val meals: List<PlannedMeal>, val note: String)

/** MP-60/62: the one fixed plan and its small chat, stored together on the device. */
@Serializable
internal data class FixedMealPlan(
    val slots: Map<String, PlannedMeal> = emptyMap(),
    val chat: List<PlannerMessage> = emptyList(),
) {
    fun meal(slot: String): PlannedMeal? = slots[slot]?.takeIf { it.items.isNotEmpty() }
    fun hasPlan(chosen: List<String>): Boolean = chosen.any { meal(it) != null }
    fun kcal(chosen: List<String>): Double = chosen.sumOf { meal(it)?.items.orEmpty().sumOf(PlannedItem::calories) }
    fun protein(chosen: List<String>): Double = chosen.sumOf { meal(it)?.items.orEmpty().sumOf(PlannedItem::protein) }

    /** Each listed slot replaces that slot; an empty `items` array clears it. */
    fun merge(changes: List<PlannedMeal>): FixedMealPlan = copy(slots = slots.toMutableMap().also { map ->
        changes.forEach { if (it.items.isEmpty()) map.remove(it.slot) else map[it.slot] = it }
    })

    fun withChat(messages: List<PlannerMessage>): FixedMealPlan = copy(chat = messages.takeLast(MAX_CHAT))
    fun cleared(): FixedMealPlan = copy(slots = emptyMap())

    companion object { const val MAX_CHAT = 24 }
}

internal object FixedMealPlanning {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(input: String): SkillValidation<PlannerChange> = try {
        SkillValidation.Valid(json.decodeFromString<PlannerChange>(input))
    } catch (_: IllegalArgumentException) {
        SkillValidation.Invalid(listOf(SkillIssue("invalid_plan", MealPlanning.PLAN_TOOL,
            "provide meals and note with the documented types")))
    }

    /**
     * MP-63: merge the change, then run MP-21 and MP-21a on the merged plan. The calorie floor
     * (MP-31) applies only when every chosen slot has items.
     */
    fun apply(change: PlannerChange, current: FixedMealPlan, chosen: List<String>, today: LocalDate,
        preferences: FoodPreferences, calorieTarget: Int?): SkillValidation<FixedMealPlan> {
        val issues = mutableListOf<SkillIssue>()
        if (change.meals.size !in 1..4) issues += SkillIssue("invalid_plan", "meals", "provide 1 to 4 slots")
        if (change.meals.map { it.slot }.let { it.size != it.toSet().size })
            issues += SkillIssue("invalid_plan", "meals", "list each slot at most once")
        change.meals.forEach {
            if (it.slot !in MealSlots.all) issues += SkillIssue("invalid_plan", "meals", "use breakfast, lunch, snack or dinner")
            else if (it.slot !in chosen) issues += SkillIssue("invalid_plan", "meals", "${it.slot} is not one of the meals the user plans")
        }
        if (issues.isNotEmpty()) return SkillValidation.Invalid(issues)
        val merged = current.merge(change.meals)
        val ordered = chosen.mapNotNull { merged.meal(it) }
        if (ordered.isEmpty()) return SkillValidation.Valid(merged)
        val checked = MealPlanning.validate(
            MealPlan(foodDate = null, scope = "full_day", meals = ordered, note = change.note.take(300)),
            today, today, preferences, calorieTarget, loggedTodayKcal = null,
            enforceFloor = chosen.all { merged.meal(it) != null })
        return when (checked) {
            is SkillValidation.Valid -> SkillValidation.Valid(merged)
            is SkillValidation.Invalid -> checked
        }
    }
}
