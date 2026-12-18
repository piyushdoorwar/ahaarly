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
/** MP-77: the slots and planned-on date a plan had before its last change. */
@Serializable
internal data class PlanSnapshot(val slots: Map<String, PlannedMeal> = emptyMap(), val plannedOn: String? = null)

@Serializable
internal data class FixedMealPlan(
    val slots: Map<String, PlannedMeal> = emptyMap(),
    val chat: List<PlannerMessage> = emptyList(),
    /** MP-75: the food day (ISO date) Claude last changed the plan; null for a plan stored before this existed. */
    val plannedOn: String? = null,
    /** MP-77: one level of undo, kept with the plan on the device. */
    val undo: PlanSnapshot? = null,
) {
    fun meal(slot: String): PlannedMeal? = slots[slot]?.takeIf { it.items.isNotEmpty() }
    fun hasPlan(chosen: List<String>): Boolean = chosen.any { meal(it) != null }
    fun kcal(chosen: List<String>): Double = chosen.sumOf { meal(it)?.items.orEmpty().sumOf(PlannedItem::calories) }
    fun protein(chosen: List<String>): Double = chosen.sumOf { meal(it)?.items.orEmpty().sumOf(PlannedItem::protein) }

    private fun snapshot() = PlanSnapshot(slots, plannedOn)

    /**
     * Each listed slot replaces that slot; an empty `items` array clears it. A change keeps the
     * previous plan as the undo level (MP-77) and, when [today] is given, stamps the planned-on date (MP-75).
     */
    fun merge(changes: List<PlannedMeal>, today: String? = null): FixedMealPlan = copy(
        slots = slots.toMutableMap().also { map ->
            changes.forEach { if (it.items.isEmpty()) map.remove(it.slot) else map[it.slot] = it }
        },
        plannedOn = today ?: plannedOn, undo = snapshot())

    /** MP-76: edit one item by hand; null `portion` keeps the text. Removing the last item clears the slot. */
    fun editItem(slot: String, index: Int, portion: String?, scale: Double): FixedMealPlan {
        val meal = meal(slot) ?: return this
        val item = meal.items.getOrNull(index) ?: return this
        val edited = PlanEdit.scaled(item, scale, portion)
        return copy(slots = slots + (slot to meal.copy(items = meal.items.toMutableList().also { it[index] = edited })), undo = snapshot())
    }

    fun removeItem(slot: String, index: Int): FixedMealPlan {
        val meal = meal(slot) ?: return this
        if (index !in meal.items.indices) return this
        val rest = meal.items.filterIndexed { i, _ -> i != index }
        return copy(slots = if (rest.isEmpty()) slots - slot else slots + (slot to meal.copy(items = rest)), undo = snapshot())
    }

    /** MP-77: restore the kept plan and spend the level; the planner chat is not edited. */
    fun undone(): FixedMealPlan = undo?.let { copy(slots = it.slots, plannedOn = it.plannedOn, undo = null) } ?: this

    fun withChat(messages: List<PlannerMessage>): FixedMealPlan = copy(chat = messages.takeLast(MAX_CHAT))
    fun cleared(): FixedMealPlan = copy(slots = emptyMap(), plannedOn = null, undo = null)

    companion object { const val MAX_CHAT = 24 }
}

/** MP-76: scale one planned item and keep its portion text honest. */
internal object PlanEdit {
    /** The amount chips: 1/2x, 3/4x, 1x, 1 1/2x and 2x of the item as it stands. */
    val scales = listOf(0.5, 0.75, 1.0, 1.5, 2.0)
    private val prefix = Regex("^[0-9.½¾ ]+ × ")

    fun scaleLabel(scale: Double): String = when (scale) {
        0.5 -> "½×"; 0.75 -> "¾×"; 1.0 -> "1×"; 1.5 -> "1½×"; 2.0 -> "2×"
        else -> String.format(java.util.Locale.US, "%.2f×", scale)
    }

    fun scaled(item: PlannedItem, scale: Double, portion: String?): PlannedItem {
        val text = portion?.trim()?.take(60)?.takeIf { it.isNotEmpty() && it != item.portion }
        val label = when {
            text != null -> text
            scale == 1.0 -> item.portion
            else -> (scaleLabel(scale).removeSuffix("×") + " × " + item.portion.replace(prefix, "")).take(60)
        }
        return item.copy(portion = label, calories = item.calories * scale, protein = item.protein * scale,
            carbohydrate = item.carbohydrate * scale, fat = item.fat * scale, fiber = item.fiber * scale)
    }
}

/** MP-74: what the Meal plan tab shows at a glance, independent of Compose. */
internal object PlanGlance {
    private fun whole(value: Double) = String.format(java.util.Locale.US, "%,d", Math.round(value))

    /** One meter line: "1,925 of 2,000 kcal" and a 0..1 fill, or the value alone without a target. */
    data class Meter(val label: String, val text: String, val fill: Float?)

    fun meter(label: String, value: Double, target: Int?, unit: String): Meter {
        val goal = target?.takeIf { it > 0 }
        return Meter(label, whole(value) + (goal?.let { " of ${whole(it.toDouble())}" } ?: "") + " $unit",
            goal?.let { (value / it).coerceIn(0.0, 1.0).toFloat() })
    }

    fun dayTotal(plan: FixedMealPlan, chosen: List<String>, pick: (PlannedItem) -> Double): Double =
        chosen.sumOf { plan.meal(it)?.items.orEmpty().sumOf(pick) }

    fun dayMacros(plan: FixedMealPlan, chosen: List<String>): String =
        "Carbs ${whole(dayTotal(plan, chosen, PlannedItem::carbohydrate))} g · " +
            "Fat ${whole(dayTotal(plan, chosen, PlannedItem::fat))} g · Estimates, not medical advice."

    fun mealLine(items: List<PlannedItem>): String =
        "${whole(items.sumOf { it.calories })} kcal · ${whole(items.sumOf { it.protein })} g protein · " +
            "${whole(items.sumOf { it.carbohydrate })} g carbs · ${whole(items.sumOf { it.fat })} g fat"

    fun slotCalories(plan: FixedMealPlan, slot: String): String? =
        plan.meal(slot)?.let { "${whole(it.items.sumOf(PlannedItem::calories))} kcal" }

    /**
     * MP-75: when the plan was made, or null with nothing planned. A plan from an earlier day (or one
     * stored without a date) says so and invites a fresh one.
     */
    fun plannedLine(plan: FixedMealPlan, chosen: List<String>, today: LocalDate): String? {
        if (!plan.hasPlan(chosen)) return null
        val day = plan.plannedOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return when {
            day == today -> "Planned today"
            day == null -> "Planned earlier. Ask for a fresh plan for today."
            else -> "Planned ${day.dayOfMonth} ${day.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)}. " +
                "Ask for a fresh plan for today."
        }
    }

    fun isStale(plan: FixedMealPlan, chosen: List<String>, today: LocalDate): Boolean =
        plan.hasPlan(chosen) && plan.plannedOn != today.toString()

    /** Chips follow the selected meal: plan the day, plan this meal, or change it (MP-75: an old plan leads with Plan my day). */
    fun prompts(plan: FixedMealPlan, chosen: List<String>, slot: String, today: LocalDate? = null): List<String> {
        val meal = MealSlots.label(slot).lowercase(java.util.Locale.ROOT)
        return when {
            !plan.hasPlan(chosen) -> listOf("Plan my day")
            plan.meal(slot) == null -> listOf("Plan my day", "Plan $meal")
            today != null && isStale(plan, chosen, today) -> listOf("Plan my day", "Swap $meal for something lighter")
            else -> listOf("Swap $meal for something lighter", "More protein at $meal")
        }
    }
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
        val merged = current.merge(change.meals, today.toString())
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
