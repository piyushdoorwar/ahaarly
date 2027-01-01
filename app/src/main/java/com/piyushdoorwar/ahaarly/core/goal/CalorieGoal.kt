package com.piyushdoorwar.ahaarly.core.goal

import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable

/** CG-02: where a weight or height came from. */
@Serializable
enum class MeasureSource { HEALTH_CONNECT, PROFILE }

/** CG-02: one weight or height reading, dated by the record time or the Profile save. */
@Serializable
data class Reading(val value: Double, val atEpochMs: Long, val offsetSeconds: Int? = null)

/** CG-02: the weight or height used, to 0.1 as read, with its source and date. */
@Serializable
data class MeasureChoice(val value: Double, val source: MeasureSource, val atEpochMs: Long)

/** CG-06: one completed food day's Health Connect aggregates; null is not read or no data. */
data class ActivityDay(val date: LocalDate, val activeKcal: Double? = null, val steps: Long? = null)

/** CG-14: which source the days with data used. */
@Serializable
enum class ActivityKind { NONE, ACTIVE_CALORIES, STEPS, MIXED }

/** CG-06, CG-07: the 7-day activity used for the credit. */
@Serializable
data class ActivitySummary(
    val daysWithData: Int,
    val averageKcal: Double,
    val kind: ActivityKind,
    val capped: Boolean,
)

/** CG-10: an input the automatic goal needs; [row] is the Daily targets row (CG-13). */
enum class MissingInput(val row: String) {
    BIRTH_YEAR("Add your birth year"),
    SEX("Add your sex"),
    WEIGHT("Add your weight"),
    HEIGHT("Add your height"),
}

/** CG-10, M7: an age outside 18 to 100. */
enum class AgeIssue(val message: String) {
    UNDER_18("Automatic goals are for adults 18 and over."),
    OVER_100("Check your birth year in Personal information."),
}

/** CG-01: everything the calculation reads. [goal] is the Profile key (lose, maintain, gain) or null. */
data class GoalInputs(
    val birthYear: Int?,
    val sex: String?,
    val goal: String?,
    val weight: MeasureChoice?,
    val height: MeasureChoice?,
    val activity: List<ActivityDay> = emptyList(),
)

/** CG-03..CG-08: a worked-out goal and the parts that explain it (CG-14). */
@Serializable
data class AutomaticGoal(
    val date: String,
    val age: Int,
    val sex: String,
    val goal: String?,
    val weight: MeasureChoice,
    val height: MeasureChoice,
    val maintenance: Int,
    val adjustment: Int,
    val floorRaise: Int,
    val credit: Int,
    val activity: ActivitySummary,
    val calories: Int,
    /** CG-09c: which activity shares worked this out; a goal stored before 2027-01-01 has none and reads as 1. */
    val shares: Int = 1,
) {
    val floor: Int get() = CalorieGoal.floorFor(sex)

    /** CG-18: the Health Connect kinds that today's number used. */
    val usedHealthKinds: Set<HealthKind> get() = buildSet {
        if (weight.source == MeasureSource.HEALTH_CONNECT) add(HealthKind.WEIGHT)
        if (height.source == MeasureSource.HEALTH_CONNECT) add(HealthKind.HEIGHT)
        if (credit > 0) when (activity.kind) {
            ActivityKind.ACTIVE_CALORIES -> add(HealthKind.ACTIVE_CALORIES)
            ActivityKind.STEPS -> add(HealthKind.STEPS)
            ActivityKind.MIXED -> { add(HealthKind.ACTIVE_CALORIES); add(HealthKind.STEPS) }
            ActivityKind.NONE -> Unit
        }
    }
}

/** CG-10: either a goal or why there is none. */
sealed interface GoalOutcome {
    data class Ready(val goal: AutomaticGoal) : GoalOutcome
    data class Unavailable(val missing: List<MissingInput>, val ageIssue: AgeIssue? = null) : GoalOutcome
}

/** CG-14: one line of the breakdown; [kcal] is null for the information line. [spoken] is for TalkBack. */
data class GoalLine(
    val text: String, val kcal: Int?, val details: List<String> = emptyList(), val spoken: String = text,
    /** CG-14, PT-15: the row on screen is [label] and [value] with [note] below; no [value] is a footnote. */
    val label: String = text, val value: String? = null, val note: String? = null,
)

/**
 * Spec 41: the automatic daily calorie goal, worked out on the phone. Pure Kotlin, no Android
 * imports. Every rounding is to the nearest 10 kcal, halves up, on exact decimals (CG-03).
 */
object CalorieGoal {
    const val AUTOMATIC = "automatic"
    const val FIXED = "fixed"
    val MODES = listOf(AUTOMATIC, FIXED)

    const val MIN_WEIGHT_KG = 30.0
    const val MAX_WEIGHT_KG = 250.0
    const val MIN_HEIGHT_CM = 120.0
    const val MAX_HEIGHT_CM = 230.0
    const val MIN_AGE = 18
    const val MAX_AGE = 100
    const val ACTIVITY_DAYS = 7
    const val MIN_ACTIVITY_DAYS = 3
    /** CG-07: lose adds half of the average up to 500 kcal, maintain and unset all of it up to 1,000, gain 110% up to 1,100. */
    const val LOSE_CREDIT_CAP = 500
    const val CREDIT_CAP = 1000
    const val GAIN_CREDIT_CAP = 1100
    /** CG-09c: raise when the shares or caps change, so today's stored goal is worked out again once. */
    const val SHARES = 2
    const val FLOOR_FEMALE = 1200
    const val FLOOR_MALE = 1500
    /** PR-17: the lowest Fixed goal the field accepts; below it the field shows its error instead. */
    const val MIN_FIXED = 500
    const val STALE_WEIGHT_DAYS = 30L
    private val SEDENTARY = BigDecimal("1.2")
    private val GOAL_SHARE = BigDecimal("0.10")
    private val LOSE_CREDIT_SHARE = BigDecimal("0.50")
    private val CREDIT_SHARE = BigDecimal("1.00")
    private val GAIN_CREDIT_SHARE = BigDecimal("1.10")
    private val KCAL_PER_STEP_DIVISOR = BigDecimal(3000)

    const val ESTIMATE_TEXT = "An estimate from a standard formula and your recent activity. It is not medical or " +
        "dietary advice. If you are pregnant or breastfeeding, have a medical condition, or are on a supervised " +
        "diet, use a Fixed goal agreed with your doctor or dietitian."

    /** CG-13: the Daily targets summary card's label, supporting line, button and short note. */
    const val SUMMARY_LABEL = "Today's goal"
    const val HOW_LABEL = "How it is worked out"
    const val SHORT_NOTE = "An estimate, not medical advice."

    /** CG-13: the summary card's number, "1,940 kcal". */
    fun summaryNumber(goal: AutomaticGoal, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String =
        "${kcal(goal.calories, locale)} kcal"

    /** CG-03: nearest 10 kcal, halves up (2,035 is 2,040; 2,034.9 is 2,030). */
    fun round10(value: BigDecimal): Int =
        value.divide(BigDecimal.TEN).setScale(0, RoundingMode.HALF_UP).multiply(BigDecimal.TEN).intValueExact()

    fun round10(value: Double): Int = round10(BigDecimal.valueOf(value))

    /** CG-01: calendar year of the food day minus the birth year. */
    fun age(foodDay: LocalDate, birthYear: Int): Int = foodDay.year - birthYear

    /** CG-05 */
    fun floorFor(sex: String): Int = if (sex == "male") FLOOR_MALE else FLOOR_FEMALE

    /** CG-29: a word of care under a Fixed goal lower than Automatic would ever give; it never blocks Save. */
    const val LOW_FIXED_NOTE = "This is low for most adults. Check with a doctor or dietitian before eating this little."

    /** CG-29: [typed] is the field's text, [sex] the Profile value on screen; not set uses the 1,200 kcal floor. */
    fun lowFixedNote(typed: String, sex: String?): String? =
        LOW_FIXED_NOTE.takeIf { com.piyushdoorwar.ahaarly.core.format.NumberText.whole(typed)?.let { it in MIN_FIXED until floorFor(sex.orEmpty()) } == true }

    /** CG-12: a stored mode wins; otherwise Fixed when a calorie target is set, else Automatic. */
    fun resolvedMode(storedMode: String?, calorieTarget: Int?): String =
        storedMode?.takeIf { it in MODES } ?: if (calorieTarget != null) FIXED else AUTOMATIC

    /** CG-12: the user has chosen when both stored modes are present and the same. */
    fun modeChosen(calorieMode: String?, proteinMode: String?): Boolean = calorieMode in MODES && calorieMode == proteinMode

    /** CG-11, CG-12: the one mode for calories and protein. Unchosen is Fixed only with a typed number. */
    fun sharedMode(calorieMode: String?, proteinMode: String?, calorieTarget: Int?, proteinTarget: Int?): String =
        if (modeChosen(calorieMode, proteinMode)) calorieMode!!
        else resolvedMode(null, calorieTarget ?: proteinTarget)

    /** CG-12: switching to Fixed fills the last Fixed number, else today's goal, else nothing. */
    fun fixedValueOnSwitch(lastFixed: Int?, todayAutomatic: Int?): Int? = lastFixed ?: todayAutomatic

    private fun tenth(value: Double): Double = BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).toDouble()

    fun validWeight(value: Double?): Boolean = value != null && value.isFinite() && value in MIN_WEIGHT_KG..MAX_WEIGHT_KG
    fun validHeight(value: Double?): Boolean = value != null && value.isFinite() && value in MIN_HEIGHT_CM..MAX_HEIGHT_CM

    /**
     * CG-02: the newest in-range Health Connect reading (an out-of-range one is skipped and the next
     * tried), against the in-range Profile value; the newer wins and a tie goes to the Profile value.
     */
    fun chooseMeasure(
        healthConnect: List<Reading>, profile: Reading?, valid: (Double?) -> Boolean,
    ): MeasureChoice? {
        // A reading that is not a finite number is skipped like an out-of-range one (CG-02).
        val hc = healthConnect.filter { it.value.isFinite() && valid(tenth(it.value)) }.maxByOrNull { it.atEpochMs }
            ?.let { MeasureChoice(tenth(it.value), MeasureSource.HEALTH_CONNECT, it.atEpochMs) }
        val typed = profile?.takeIf { it.value.isFinite() && valid(tenth(it.value)) }
            ?.let { MeasureChoice(tenth(it.value), MeasureSource.PROFILE, it.atEpochMs) }
        return when {
            hc == null -> typed
            typed == null -> hc
            hc.atEpochMs > typed.atEpochMs -> hc
            else -> typed
        }
    }

    fun chooseWeight(healthConnect: List<Reading>, profile: Reading?): MeasureChoice? =
        chooseMeasure(healthConnect, profile, ::validWeight)

    fun chooseHeight(healthConnect: List<Reading>, profile: Reading?): MeasureChoice? =
        chooseMeasure(healthConnect, profile, ::validHeight)

    /** CG-06: active calories above 0 first, else steps above 0 converted by weight, else no data. */
    fun activityValue(day: ActivityDay, weightKg: Double): Pair<BigDecimal, ActivityKind>? {
        val active = day.activeKcal?.takeIf { it.isFinite() && it > 0 }
        if (active != null) return BigDecimal.valueOf(active) to ActivityKind.ACTIVE_CALORIES
        val steps = day.steps?.takeIf { it > 0 } ?: return null
        val kcal = BigDecimal.valueOf(steps).multiply(BigDecimal.valueOf(weightKg))
            .divide(KCAL_PER_STEP_DIVISOR, 10, RoundingMode.HALF_UP)
        return kcal to ActivityKind.STEPS
    }

    /** The 7 completed food days before [foodDay], oldest first (CG-06). */
    fun activityDates(foodDay: LocalDate): List<LocalDate> =
        (ACTIVITY_DAYS.toLong() downTo 1L).map(foodDay::minusDays)

    /** CG-07: the share of the activity average credited for [goal] (null counts as maintain). */
    fun creditShare(goal: String?): BigDecimal = when (goal) {
        "lose" -> LOSE_CREDIT_SHARE
        "gain" -> GAIN_CREDIT_SHARE
        else -> CREDIT_SHARE
    }

    /** CG-07: the most the activity credit adds for [goal] (null counts as maintain). */
    fun creditCap(goal: String?): Int = when (goal) {
        "lose" -> LOSE_CREDIT_CAP
        "gain" -> GAIN_CREDIT_CAP
        else -> CREDIT_CAP
    }

    /** CG-06, CG-07: the mean over days with data and the capped credit for [goal]; today is never counted. */
    fun activity(days: List<ActivityDay>, foodDay: LocalDate, weightKg: Double, goal: String? = null): Pair<ActivitySummary, Int> {
        val window = activityDates(foodDay).toSet()
        val values = days.filter { it.date in window }.distinctBy { it.date }.mapNotNull { activityValue(it, weightKg) }
        if (values.isEmpty()) return ActivitySummary(0, 0.0, ActivityKind.NONE, false) to 0
        val average = values.fold(BigDecimal.ZERO) { sum, (kcal, _) -> sum.add(kcal) }
            .divide(BigDecimal(values.size), 10, RoundingMode.HALF_UP)
        val kinds = values.map { it.second }.toSet()
        val kind = if (kinds.size > 1) ActivityKind.MIXED else kinds.single()
        if (values.size < MIN_ACTIVITY_DAYS) return ActivitySummary(values.size, average.toDouble(), kind, false) to 0
        val cap = creditCap(goal)
        val raw = round10(average.multiply(creditShare(goal)))
        val credit = minOf(cap, raw)
        return ActivitySummary(values.size, average.toDouble(), kind, raw > cap) to credit
    }

    /** CG-10: what is missing, in the row order of CG-13, plus any age issue. */
    fun missing(inputs: GoalInputs, foodDay: LocalDate): GoalOutcome.Unavailable? {
        val missing = buildList {
            if (inputs.birthYear == null) add(MissingInput.BIRTH_YEAR)
            if (inputs.sex !in listOf("female", "male")) add(MissingInput.SEX)
            if (inputs.weight == null || !validWeight(inputs.weight.value)) add(MissingInput.WEIGHT)
            if (inputs.height == null || !validHeight(inputs.height.value)) add(MissingInput.HEIGHT)
        }
        val ageIssue = inputs.birthYear?.let { age(foodDay, it) }?.let {
            when {
                it < MIN_AGE -> AgeIssue.UNDER_18
                it > MAX_AGE -> AgeIssue.OVER_100
                else -> null
            }
        }
        return if (missing.isEmpty() && ageIssue == null) null else GoalOutcome.Unavailable(missing, ageIssue)
    }

    /** CG-01..CG-08 and CG-10: today's goal for [foodDay], or why there is none. */
    fun compute(inputs: GoalInputs, foodDay: LocalDate): GoalOutcome {
        missing(inputs, foodDay)?.let { return it }
        val sex = requireNotNull(inputs.sex)
        val weight = requireNotNull(inputs.weight)
        val height = requireNotNull(inputs.height)
        val age = age(foodDay, requireNotNull(inputs.birthYear))
        val goal = inputs.goal?.takeIf { it in GOAL_KEYS }
        val resting = BigDecimal.TEN.multiply(BigDecimal.valueOf(weight.value))
            .add(BigDecimal("6.25").multiply(BigDecimal.valueOf(height.value)))
            .subtract(BigDecimal(5 * age))
            .add(BigDecimal(if (sex == "male") 5 else -161))
        val maintenance = round10(resting.multiply(SEDENTARY))
        val step = round10(BigDecimal(maintenance).multiply(GOAL_SHARE))
        val adjustment = when (goal) {
            "lose" -> -step
            "gain" -> step
            else -> 0
        }
        val planned = maintenance + adjustment
        val floorRaise = maxOf(0, floorFor(sex) - planned)
        val (activity, credit) = activity(inputs.activity, foodDay, weight.value, goal)
        return GoalOutcome.Ready(AutomaticGoal(
            date = foodDay.toString(), age = age, sex = sex, goal = goal,
            weight = weight, height = height,
            maintenance = maintenance, adjustment = adjustment, floorRaise = floorRaise,
            credit = credit, activity = activity,
            calories = planned + floorRaise + credit, shares = SHARES,
        ))
    }

    private val GOAL_KEYS = setOf("lose", "maintain", "gain")

    /** A whole number of kcal with grouping, such as `2,040`. */
    fun kcal(value: Int, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String =
        NumberFormat.getIntegerInstance(locale).format(value.toLong())

    private fun signed(value: Int, locale: Locale): String = when {
        value > 0 -> "+${kcal(value, locale)} kcal"
        value < 0 -> "\u2212${kcal(-value, locale)} kcal"
        else -> "0 kcal"
    }

    /** CG-14: TalkBack reads the signs as words. */
    fun spoken(text: String): String = text.replace("\u2212", "minus ").replace("+", "plus ").replace("%", " percent")

    private fun weightText(value: Double): String = BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).toPlainString()
    private fun heightText(value: Double): String =
        BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().let {
            if (it.scale() < 0) it.setScale(0) else it
        }.toPlainString()

    private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    private fun sourceText(choice: MeasureChoice, zone: ZoneId): String = when (choice.source) {
        MeasureSource.HEALTH_CONNECT -> "Health Connect, " + DAY_MONTH.format(Instant.ofEpochMilli(choice.atEpochMs).atZone(zone))
        MeasureSource.PROFILE -> "Profile"
    }

    /** CG-14: the weight used is more than 30 days older than the food day. */
    fun weightIsStale(goal: AutomaticGoal, zone: ZoneId): Boolean {
        val weighed = Instant.ofEpochMilli(goal.weight.atEpochMs).atZone(zone).toLocalDate()
        return weighed.plusDays(STALE_WEIGHT_DAYS) < LocalDate.parse(goal.date)
    }

    /** CG-14: the breakdown lines; every line with a [GoalLine.kcal] adds up to [AutomaticGoal.calories]. */
    fun breakdown(goal: AutomaticGoal, zone: ZoneId, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): List<GoalLine> {
        fun row(label: String, value: String, kcal: Int, details: List<String> = emptyList()) =
            "$label $value".let { GoalLine(it, kcal, details, spoken(it), label, value) }
        val goalText = when (goal.goal) {
            "lose" -> "Goal: lose weight"
            "gain" -> "Goal: gain weight"
            "maintain" -> "Goal: maintain weight"
            else -> "Goal not set, so maintaining"
        }
        val activity = goal.activity
        val activityDetails = if (activity.daysWithData < MIN_ACTIVITY_DAYS) {
            listOf("Not enough activity data in the last 7 days (${activity.daysWithData} of $ACTIVITY_DAYS days)")
        } else {
            val average = kcal(BigDecimal.valueOf(activity.averageKcal).setScale(0, RoundingMode.HALF_UP).toInt(), locale)
            val of = when (activity.kind) {
                ActivityKind.STEPS -> "of steps, as calories"
                ActivityKind.MIXED -> "from active calories and steps"
                else -> "of active calories"
            }
            // CG-09c: a stored goal the rework has not reached yet is described by the shares it was worked out with.
            val earlier = goal.shares < SHARES
            val share = when (goal.goal) {
                "lose" -> if (earlier) "A quarter" else "Half"
                "gain" -> if (earlier) "Half" else "110%"
                else -> if (earlier) "Half" else "All"
            }
            val cap = if (!earlier) creditCap(goal.goal) else if (goal.goal == "lose") 250 else 500
            listOfNotNull(
                "$share of your $average kcal daily average $of over " +
                    "${activity.daysWithData} of the last $ACTIVITY_DAYS days",
                "Capped at ${kcal(cap, locale)} kcal".takeIf { activity.capped },
            )
        }
        val from = "From: ${goal.age} years, ${goal.sex}, ${weightText(goal.weight.value)} kg (${sourceText(goal.weight, zone)}), " +
            "${heightText(goal.height.value)} cm (${sourceText(goal.height, zone)})"
        return listOfNotNull(
            row("Everyday needs", "${kcal(goal.maintenance, locale)} kcal", goal.maintenance),
            row(goalText, signed(goal.adjustment, locale), goal.adjustment),
            row("Raised to the ${kcal(goal.floor, locale)} kcal minimum", signed(goal.floorRaise, locale), goal.floorRaise)
                .takeIf { goal.floorRaise > 0 },
            row("Recent activity", signed(goal.credit, locale), goal.credit, activityDetails),
            GoalLine(from, null, listOfNotNull(
                "Weighed more than a month ago. A newer weight gives a better estimate.".takeIf { weightIsStale(goal, zone) },
            ), spoken(from)),
        )
    }

    /** CG-13: "Today: 1,940 kcal". */
    fun todayText(goal: AutomaticGoal, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String =
        "Today: ${kcal(goal.calories, locale)} kcal"

    /**
     * CG-18: the profile block's calorie line. Fixed sends the typed number; Automatic sends today's
     * goal only when every Health Connect kind it used is shared with Claude (HX-01).
     */
    fun claudeLine(mode: String, fixedTarget: Int?, today: AutomaticGoal?, sharedKinds: Set<HealthKind>): String? =
        if (mode == AUTOMATIC) today?.takeIf { sharedKinds.containsAll(it.usedHealthKinds) }
            ?.let { "Daily calorie target: ${it.calories} kcal (automatic estimate for today)" }
        else fixedTarget?.let { "Daily calorie target: $it kcal" }

}
