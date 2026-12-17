package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import com.piyushdoorwar.ahaarly.core.model.PreferenceCatalog
import java.time.LocalDate
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** MP-10: nullable nutrient values mean unreported, not zero. */
internal data class DigestFood(val date: LocalDate, val name: String, val nutrients: Map<String, Double>)

internal data class DigestDay(
    val date: LocalDate, val targets: DailyTargets, val food: List<DigestFood>,
    val sourceComplete: Boolean = true,
) {
    fun total(key: String): Double? = food.mapNotNull { it.nutrients[key]?.takeIf { n -> n.isFinite() && n >= 0 } }
        .takeIf { it.isNotEmpty() }?.sum()?.takeIf(Double::isFinite)

    fun completeTotal(key: String): Double? =
        total(key)?.takeIf { sourceComplete && food.all { row -> row.nutrients[key]?.let { it.isFinite() && it >= 0 } == true } }

    val dishes: List<String> get() = food.map { it.name.trim().replace(Regex("\\s+"), " ").take(60) }
        .filter(String::isNotBlank).distinctBy { it.lowercase(Locale.ROOT) }.take(8)
}

internal data class WeekDigest(val today: LocalDate, val days: List<DigestDay>, val includeFiber: Boolean,
    val externalNote: String? = null) {
    val todayEnergy: Double? get() = days.singleOrNull { it.date == today }?.completeTotal("kcal")
    val todayProtein: Double? get() = days.singleOrNull { it.date == today }?.completeTotal("protein_g")
    private val completed get() = days.filter { it.date < today }
    fun average(key: String): Double? {
        if (completed.any { !it.sourceComplete }) return null
        val values = completed.mapNotNull { it.completeTotal(key) }
        return values.takeIf { it.isNotEmpty() }?.let { known ->
            known.sumOf { it / known.size }.takeIf(Double::isFinite)
        }
    }
    val threeDayNet: Double? get() {
        val last = completed.takeLast(3)
        if (last.size != 3) return null
        val differences = last.map { day ->
            val actual = day.completeTotal("kcal") ?: return null
            val target = day.targets.calories?.takeIf { it > 0 } ?: return null
            actual - target
        }
        return differences.sum().takeIf(Double::isFinite)
    }

    /** MP-10: all eight dates and summary survive trimming; shorten dish names before dropping lines. */
    fun text(): String {
        fun amount(value: Double?) = value?.let {
            // Bound even corrupted historical magnitudes so all dates and the footer survive.
            if (kotlin.math.abs(it) >= 1e9) "%.2e".format(Locale.ROOT, it)
            else "%.1f".format(Locale.ROOT, it).removeSuffix(".0")
        } ?: "unknown"
        fun value(day: DigestDay, key: String, target: Int? = null): String {
            val n = day.total(key)
            return amount(n) + (if (n != null && day.completeTotal(key) == null) " partial" else "") +
                (target?.let { "/$it" } ?: "")
        }
        val headers = days.map { day ->
            if (day.food.isEmpty()) "${day.date}: no data" + if (!day.sourceComplete) " (source incomplete)" else ""
            else "${day.date}: kcal ${value(day, "kcal", day.targets.calories)}, protein ${value(day, "protein_g", day.targets.protein)} g" +
                if (includeFiber) ", fiber ${value(day, "fiber_g")} g" else ""
        }
        val footer = "7-day averages (complete reported days only): kcal ${amount(average("kcal"))}, protein ${amount(average("protein_g"))} g" +
            (if (includeFiber) ", fiber ${amount(average("fiber_g"))} g" else "") +
            "\n3 completed days net vs calorie target: ${amount(threeDayNet)} kcal." +
            "\nToday so far: ${amount(todayEnergy)} kcal (unknown is not zero)." +
            (externalNote?.let { "\n${it.take(160)}" } ?: "")
        val prefix = "Food-day digest (7 completed days and today; estimates):\n"
        val remaining = (2000 - prefix.length - headers.sumOf { it.length + 1 } - footer.length - 1).coerceAtLeast(0)
        val perDay = remaining / days.size.coerceAtLeast(1)
        val lines = days.zip(headers).map { (day, header) ->
            val dishes = day.dishes.joinToString(", ")
            val suffix = if (dishes.isBlank() || perDay < 12) "" else " | dishes: " + dishes.take(perDay - 10)
            header + suffix
        }
        return (prefix + lines.joinToString("\n") + "\n" + footer).take(2000)
    }
}

internal fun weekDigest(today: LocalDate, foods: List<DigestFood>, targets: (LocalDate) -> DailyTargets,
    includeFiber: Boolean, externalNote: String? = null, sourceComplete: Boolean = true): WeekDigest {
    val grouped = foods.groupBy(DigestFood::date)
    return WeekDigest(today, (7L downTo 0L).map { offset ->
        val day = today.minusDays(offset)
        DigestDay(day, targets(day), grouped[day].orEmpty(), sourceComplete)
    }, includeFiber, externalNote)
}

/** MP-20: all fields required, including nullable food_date. */
@Serializable
internal data class MealPlan(
    @SerialName("food_date") val foodDate: String?,
    val scope: String,
    val meals: List<PlannedMeal>,
    val note: String,
) {
    val calories: Double get() = meals.sumOf { meal -> meal.items.sumOf { it.calories } }
    val protein: Double get() = meals.sumOf { meal -> meal.items.sumOf { it.protein } }
}

@Serializable
internal data class PlannedMeal(val slot: String, val title: String, val items: List<PlannedItem>)

@Serializable
internal data class PlannedItem(
    val name: String, val portion: String,
    @SerialName("calories_kcal") val calories: Double,
    @SerialName("protein_g") val protein: Double,
    @SerialName("carbohydrate_g") val carbohydrate: Double,
    @SerialName("fat_g") val fat: Double,
    @SerialName("fiber_g") val fiber: Double,
    @SerialName("animal_products") val animalProducts: List<String>,
    val allergens: List<String>,
)

internal object MealPlanning {
    const val PLAN_TOOL = "propose_meal_plan"
    const val DIGEST_TOOL = "get_week_digest"
    val animalProducts = setOf("meat", "poultry", "fish", "shellfish", "egg", "dairy", "honey")
    val mealSlots = setOf("breakfast", "lunch", "snack", "dinner")
    private val flesh = setOf("meat", "poultry", "fish", "shellfish")
    private fun normalized(name: String): String =
        java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT).trim().replace(Regex("\\s+"), " ")
    private fun words(name: String): Set<String> =
        normalized(name).split(Regex("[^\\p{L}\\p{N}]+")).filter(String::isNotBlank).toSet()
    fun floor(target: Int?): Double = maxOf(1200.0, (target?.takeIf { it > 0 }?.toDouble() ?: 1200.0) - 500.0)

    fun parse(input: String): SkillValidation<MealPlan> = try {
        SkillValidation.Valid(Json.decodeFromString<MealPlan>(input))
    } catch (_: IllegalArgumentException) {
        SkillValidation.Invalid(listOf(SkillIssue("invalid_plan", PLAN_TOOL,
            "provide all required fields with the documented types")))
    }

    /** MP-21: reject invalid plans before displaying or persisting anything. */
    fun validate(plan: MealPlan, today: LocalDate, defaultDay: LocalDate, preferences: FoodPreferences,
        calorieTarget: Int?, loggedTodayKcal: Double?, enforceFloor: Boolean = true): SkillValidation<MealPlan> {
        val issues = mutableListOf<SkillIssue>()
        fun reject(path: String, reason: String) { issues += SkillIssue("invalid_plan", path, reason) }
        val date = if (plan.foodDate == null) defaultDay else runCatching { LocalDate.parse(plan.foodDate) }.getOrNull()
        if (date != today && date != today.plusDays(1)) reject("food_date", "choose today or tomorrow")
        if (plan.scope !in setOf("full_day", "rest_of_day")) reject("scope", "choose full_day or rest_of_day")
        if (plan.scope == "rest_of_day" && date != today) reject("scope", "rest_of_day is only for today")
        if (plan.meals.size !in 1..6) reject("meals", "provide 1 to 6 meals")
        if (plan.note.length > 300) reject("note", "use at most 300 characters")
        plan.meals.groupingBy(PlannedMeal::slot).eachCount().forEach { (slot, count) ->
            if (slot !in mealSlots || count > if (slot == "snack") 2 else 1)
                reject("meals", "use valid slots; only snack may occur twice")
        }
        val forbiddenAnimals = when (preferences.diet) {
            "vegan" -> animalProducts
            "vegetarian", "jain" -> flesh + "egg"
            "eggetarian" -> flesh
            "pescatarian" -> setOf("meat", "poultry")
            else -> emptySet()
        }
        if (preferences.diet != null && preferences.diet !in PreferenceCatalog.diets)
            reject("diet", "review the unrecognized dietary restriction in Profile")
        if (preferences.addOns.any { it !in PreferenceCatalog.addOns })
            reject("add_ons", "review the unrecognized dietary restriction in Profile")
        if (preferences.allergies.any { it !in PreferenceCatalog.allergies })
            reject("allergies", "review the unrecognized allergy in Profile")
        if ("other" in preferences.allergies && preferences.otherAllergy.isBlank())
            reject("allergies", "specify the other allergy in Profile")
        plan.meals.forEachIndexed { mealIndex, meal ->
            val path = "meals[$mealIndex]"
            if (meal.title.isBlank() || meal.title.length > 60) reject("$path.title", "provide a title up to 60 characters")
            if (meal.items.size !in 1..6) reject("$path.items", "provide 1 to 6 items")
            meal.items.forEachIndexed { i, item ->
                val itemPath = "$path.items[$i]"
                if (item.name.isBlank() || item.name.length > 120) reject("$itemPath.name", "provide a food name up to 120 characters")
                if (item.portion.isBlank() || item.portion.length > 80) reject("$itemPath.portion", "provide a portion up to 80 characters")
                mapOf("calories_kcal" to item.calories, "protein_g" to item.protein,
                    "carbohydrate_g" to item.carbohydrate, "fat_g" to item.fat, "fiber_g" to item.fiber).forEach { (key, n) ->
                    if (!n.isFinite() || n < 0) reject("$itemPath.$key", "use a finite nonnegative estimate")
                }
                // MP-21a: never let missing or contradictory model tags bypass obvious restrictions.
                val description = normalized(item.name + " " + item.portion)
                val names = words(description)
                val namedAnimals = PreferenceCatalog.planningAnimalWords.filterValues { matches ->
                    names.any { it in matches }
                }.keys
                val animals = item.animalProducts.toSet() + namedAnimals
                if (animals.any { it !in animalProducts || it in forbiddenAnimals })
                    reject("$itemPath.animal_products", "animal products or item description conflict with the selected diet or are unknown")
                val inferredAllergens = PreferenceCatalog.planningAnimalAllergens.filterKeys { it in animals }
                    .values.flatten().toSet()
                val namedAllergens = PreferenceCatalog.planningAllergenWords.filterValues { matches ->
                    names.any { it in matches }
                }.keys
                val allergens = item.allergens.toSet() + inferredAllergens + namedAllergens
                if (allergens.any { it !in PreferenceCatalog.allergies || it in preferences.allergies })
                    reject("$itemPath.allergens", "allergen declaration, animal product or item description conflicts with Profile or is unknown")
                if (preferences.avoidedFoods.any { it.isNotBlank() && description.contains(normalized(it)) })
                    reject("$itemPath.name", "contains a food the user avoids")
                if ("other" in preferences.allergies && preferences.otherAllergy.isNotBlank() &&
                    description.contains(normalized(preferences.otherAllergy)))
                    reject("$itemPath.name", "contains the user's other allergy")
                val rules = preferences.addOns + listOfNotNull(preferences.diet) +
                    if ("halal" in preferences.addOns) setOf("no_pork", "no_alcohol") else emptySet()
                if (rules.any { rule -> PreferenceCatalog.planningRestrictionWords[rule].orEmpty().any { it in names } })
                    reject("$itemPath.name", "conflicts with the selected dietary restriction")
                if ("halal" in preferences.addOns) {
                    val explicitlyNonHalal = Regex("\\b(?:non|not)\\s*[-–—]?\\s*halal\\b").containsMatchIn(description)
                    if (explicitlyNonHalal || names.any { it in setOf("gelatin", "gelatine") })
                        reject("$itemPath.name", "use a clearly halal option without ambiguous gelatin; ask if uncertain")
                    if (animals.any { it in setOf("meat", "poultry") } && "halal" !in names)
                        reject("$itemPath.name", "identify an explicitly halal meat or poultry option, or choose a compatible alternative; do not claim certification")
                }
            }
        }
        val consumed = if (plan.scope == "rest_of_day") loggedTodayKcal?.takeIf { it.isFinite() && it >= 0 } else 0.0
        if (consumed == null) reject("scope", "today's consumed calories are unknown; ask or provide a full-day plan")
        else if (!(plan.calories + consumed).isFinite() || (enforceFloor && plan.calories + consumed < floor(calorieTarget)))
            reject("meals", "planned day must meet the calorie floor of ${floor(calorieTarget).toInt()} kcal with a finite total")
        val items = plan.meals.flatMap { it.items }
        if (listOf(plan.protein, items.sumOf { it.carbohydrate }, items.sumOf { it.fat },
                items.sumOf { it.fiber }).any { !it.isFinite() })
            reject("meals", "aggregate nutrient totals must be finite")
        return if (issues.isEmpty()) SkillValidation.Valid(plan.copy(foodDate = requireNotNull(date).toString()))
        else SkillValidation.Invalid(issues)
    }

    val guide = """
        When the user asks for a meal plan or what to eat next, call get_week_digest first (unless supplied in this turn).
        Do not call it for ordinary logging. Use the food day, local time, preferences and country, when set.
        Avoid repeating recent dishes unless requested. Treat allergies, diet, restrictions and foods to avoid as hard rules;
        do not guess ingredients, and explain that estimates cannot guarantee allergen safety. Focus and cuisines are preferences.
        Use seasonal/available foods when reasonably known; do not assume location. Only plan today or tomorrow.
        If today's logged energy is unknown, ask or make a full-day plan; do not treat missing data as zero.
        After three completed comparable days net over target by more than 500 kcal, an optional gentle adjustment is at most
        300 kcal below target per day for at most three days, never below the app's floor. No compensation for undereating,
        fasting, skipping meals, judgmental wording, or deliberate restriction without a target. Keep wording neutral.
        If the user asks to change a plan, send a new complete plan. propose_meal_plan is the final tool call of the turn.
        If the user asks to discard a plan in chat, explain that planning alone does not log food and direct them to Discard plan
        on the active plan card, if one remains; do not claim it was discarded by chat, or promise that it disappears.
        Only the explicit app control changes the discard state. A discarded plan stays in history, cannot start Log this,
        and does not undo logged meals or independent open logging reviews. Trust app-reported plan state.
        Explain in at most three sentences; let the app compute totals. A plan is not food eaten, never log it automatically.
        If a restriction is unclear or cannot be satisfied safely, ask a short question instead of proposing a plan.
    """.trimIndent()
}
