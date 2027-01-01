package com.piyushdoorwar.ahaarly.core.plan

import com.piyushdoorwar.ahaarly.core.chat.MealPlanning
import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import kotlin.math.roundToLong

/** MP-83: what today already holds. A null total is not completely known, so that target is not checked. */
internal data class LoggedToday(
    val slots: Set<String> = emptySet(),
    val calories: Double? = 0.0,
    val protein: Double? = 0.0,
)

/** MP-82: today's targets and what decides the calorie band. */
internal data class DayTargets(val calories: Int?, val protein: Int?, val sex: String? = null, val easing: Boolean = false)

/** One checked target: the day's rounded total and the band it has to be in. */
internal data class TargetLine(val total: Long, val least: Long, val most: Long, val passes: Boolean) {
    val short: Boolean get() = !passes && total < least
    val over: Boolean get() = !passes && !short
    val distance: Long get() = if (passes) 0 else if (short) least - total else total - most
}

internal data class TargetCheck(val calories: TargetLine?, val protein: TargetLine?) {
    private val lines get() = listOfNotNull(calories, protein)
    val met: Int get() = lines.count { it.passes }
    val passes: Boolean get() = lines.all { it.passes }
    val short: Boolean get() = lines.any { it.short } && lines.none { it.over }
}

/** MP-82, MP-83: the app checks the sums itself. */
internal object PlanTargets {
    const val FILL_GAP = "Fill the gap"
    private const val BAND = 100
    private const val EASED = 300
    /** MP-83: what each meal still to come may always use. */
    private const val ROOM_PER_MEAL = 300L
    private val mainMeals = setOf("breakfast", "lunch", "dinner")

    /** The calorie band of MP-82 before food already logged is considered. */
    fun calorieBand(target: Int, sex: String?, easing: Boolean): LongRange {
        val floor = MealPlanning.floor(target, sex).roundToLong()
        if (target < floor) return floor..floor + BAND
        return maxOf((target - if (easing) EASED else BAND).toLong(), floor)..(target + BAND).toLong()
    }

    /** MP-83: the check, or null when this plan is not one to check. */
    fun check(plan: FixedMealPlan, chosen: List<String>, skipped: Set<String>, logged: LoggedToday,
        targets: DayTargets): TargetCheck? {
        if (chosen.size < 2) return null
        val toCome = chosen.filter { it !in logged.slots && it !in skipped }
        if (toCome.isEmpty() || toCome.any { plan.meal(it) == null }) return null
        val planned = chosen.filter { it !in logged.slots }.flatMap { plan.meal(it)?.items.orEmpty() }
        val calories = targets.calories?.takeIf { it > 0 }?.let { target ->
            val eaten = logged.calories ?: return@let null
            val total = (eaten + planned.sumOf(PlannedItem::calories)).roundToLong()
            val band = calorieBand(target, targets.sex, targets.easing)
            val most = maxOf(band.last, eaten.roundToLong() + ROOM_PER_MEAL * toCome.count { it in mainMeals })
            TargetLine(total, band.first, most, total in band.first..most)
        }
        val protein = targets.protein?.takeIf { it > 0 }?.let { target ->
            val eaten = logged.protein ?: return@let null
            val total = (eaten + planned.sumOf(PlannedItem::protein)).roundToLong()
            // At least the target and at most 1.15 times it, compared in whole numbers.
            TargetLine(total, target.toLong(), 23L * target / 20, total >= target && 20 * total <= 23L * target)
        }
        return if (calories == null && protein == null) null else TargetCheck(calories, protein)
    }

    /** MP-86: a complete plan that is short and not over anywhere. */
    fun canFill(plan: FixedMealPlan, chosen: List<String>, skipped: Set<String>, logged: LoggedToday,
        targets: DayTargets): Boolean = check(plan, chosen, skipped, logged, targets)?.short == true
}
