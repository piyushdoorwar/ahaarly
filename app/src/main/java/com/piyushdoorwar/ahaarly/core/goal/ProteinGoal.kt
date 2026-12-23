package com.piyushdoorwar.ahaarly.core.goal

import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable

/** PT-05: which column of the operator's table applies. */
@Serializable
enum class ProteinColumn { SEDENTARY, ACTIVE, STRENGTH }

/** PT-04..PT-09: a worked-out protein target and the parts that explain it (PT-15). */
@Serializable
data class AutomaticProtein(
    val date: String,
    val age: Int,
    val goal: String?,
    /** PT-01: the stored strength answer; null is unanswered. */
    val strength: String?,
    val weight: MeasureChoice,
    val height: MeasureChoice,
    val weightUsedKg: Double,
    val column: ProteinColumn,
    val gramsPerKg: Double,
    val ageRaised: Boolean,
    val activity: ActivitySummary,
    /** PT-09: the target, which is the low end of the range. */
    val grams: Int,
    val upperGrams: Int? = null,
) {
    /** PT-05: activity chooses the column only without strength training. */
    val activityDecides: Boolean get() = ProteinGoal.activityDecides(strength)

    /** PT-19: the Health Connect kinds that today's number used. */
    val usedHealthKinds: Set<HealthKind> get() = buildSet {
        if (weight.source == MeasureSource.HEALTH_CONNECT) add(HealthKind.WEIGHT)
        if (height.source == MeasureSource.HEALTH_CONNECT) add(HealthKind.HEIGHT)
        if (activityDecides && activity.daysWithData >= CalorieGoal.MIN_ACTIVITY_DAYS) when (activity.kind) {
            ActivityKind.ACTIVE_CALORIES -> add(HealthKind.ACTIVE_CALORIES)
            ActivityKind.STEPS -> add(HealthKind.STEPS)
            ActivityKind.MIXED -> { add(HealthKind.ACTIVE_CALORIES); add(HealthKind.STEPS) }
            ActivityKind.NONE -> Unit
        }
    }
}

/** PT-03: either a target or why there is none. Sex is never missing (PT-02). */
sealed interface ProteinOutcome {
    data class Ready(val target: AutomaticProtein) : ProteinOutcome
    data class Unavailable(val missing: List<MissingInput>, val ageMessage: String? = null) : ProteinOutcome
}

/** PT-01..PT-19: the automatic daily protein target, worked out on the phone. Pure Kotlin. */
object ProteinGoal {
    const val STRENGTH_NONE = "none"
    const val STRENGTH_ONE = "one"
    const val STRENGTH_TWO_PLUS = "two_plus"
    val STRENGTH = linkedMapOf(STRENGTH_NONE to "None", STRENGTH_ONE to "1 day a week", STRENGTH_TWO_PLUS to "2 or more days a week")
    const val STRENGTH_HELPER = "Exercises that work your muscles against weight or resistance, such as weights, " +
        "bands or push-ups. Used for the automatic protein target."

    const val UNDER_18 = "Automatic targets are for adults 18 and over."
    const val ESTIMATE_TEXT = "An estimate from your weight, height, age, goal and training. It is not medical or " +
        "dietary advice. If you have kidney disease, are pregnant or breastfeeding, have another medical condition " +
        "or are on a supervised diet, use a Fixed target agreed with your doctor or dietitian."
    const val SHORT_NOTE = "An estimate. With kidney disease or in pregnancy, use Fixed."
    const val SUMMARY_LABEL = "Today's protein target"
    const val SUMMARY_SUPPORT = "Worked out from your profile and recent activity"
    const val HOW_DESCRIPTION = "How the protein target is worked out"
    const val ADD_STRENGTH_ROW = "Add your strength training"

    private val ACTIVE_KCAL = BigDecimal(300)
    private val BMI_CAP = BigDecimal(25)
    private val AGE_FLOOR_RATE = BigDecimal("1.2")
    private const val AGE_FLOOR_FROM = 65
    private val FIVE = BigDecimal(5)

    fun activityDecides(strength: String?): Boolean = strength != STRENGTH_ONE && strength != STRENGTH_TWO_PLUS

    /** PT-08: the nearest 5 g, halves up, on exact decimals. */
    fun round5(value: BigDecimal): Int = value.divide(FIVE).setScale(0, RoundingMode.HALF_UP).multiply(FIVE).intValueExact()

    private fun rate(column: ProteinColumn, goal: String?): BigDecimal {
        val maintain = goal != "lose" && goal != "gain"
        return BigDecimal(when (column) {
            ProteinColumn.SEDENTARY -> if (maintain) "1.0" else "1.2"
            ProteinColumn.ACTIVE -> if (maintain) "1.2" else "1.4"
            ProteinColumn.STRENGTH -> if (maintain) "1.4" else "1.6"
        })
    }

    private fun upperRate(goal: String?): BigDecimal = BigDecimal(when (goal) { "lose" -> "2.4"; "gain" -> "2.2"; else -> "1.6" })

    /** PT-02..PT-10: today's target for [foodDay], or why there is none. Sex in [inputs] is not read. */
    fun compute(inputs: GoalInputs, strength: String?, foodDay: LocalDate): ProteinOutcome {
        val weight = inputs.weight?.takeIf { CalorieGoal.validWeight(it.value) }
        val height = inputs.height?.takeIf { CalorieGoal.validHeight(it.value) }
        val age = inputs.birthYear?.let { CalorieGoal.age(foodDay, it) }
        val ageMessage = age?.let {
            when {
                it < CalorieGoal.MIN_AGE -> UNDER_18
                it > CalorieGoal.MAX_AGE -> AgeIssue.OVER_100.message
                else -> null
            }
        }
        if (age == null || weight == null || height == null || ageMessage != null) {
            return ProteinOutcome.Unavailable(listOfNotNull(
                MissingInput.BIRTH_YEAR.takeIf { age == null },
                MissingInput.WEIGHT.takeIf { weight == null },
                MissingInput.HEIGHT.takeIf { height == null },
            ), ageMessage)
        }
        val goal = inputs.goal?.takeIf { it == "lose" || it == "maintain" || it == "gain" }
        val answer = strength?.takeIf { it in STRENGTH }
        // PT-06: the calorie goal's daily values, with the actual weight.
        val activity = CalorieGoal.activity(inputs.activity, foodDay, weight.value, goal).first
        val active = activity.daysWithData >= CalorieGoal.MIN_ACTIVITY_DAYS &&
            average(inputs.activity, foodDay, weight.value) >= ACTIVE_KCAL
        val column = when {
            answer == STRENGTH_TWO_PLUS -> ProteinColumn.STRENGTH
            answer == STRENGTH_ONE || active -> ProteinColumn.ACTIVE
            else -> ProteinColumn.SEDENTARY
        }
        val tableRate = rate(column, goal)
        val perKg = if (age >= AGE_FLOOR_FROM) tableRate.max(AGE_FLOOR_RATE) else tableRate
        // PT-04: capped at the weight that gives BMI 25, with no rounding before multiplying.
        val metres = BigDecimal.valueOf(height.value).movePointLeft(2)
        val used = BigDecimal.valueOf(weight.value).min(BMI_CAP.multiply(metres).multiply(metres))
        return ProteinOutcome.Ready(AutomaticProtein(
            date = foodDay.toString(), age = age, goal = goal, strength = answer, weight = weight, height = height,
            weightUsedKg = used.toDouble(), column = column, gramsPerKg = perKg.toDouble(),
            ageRaised = perKg > tableRate, activity = activity,
            grams = round5(perKg.multiply(used)),
            upperGrams = if (column == ProteinColumn.STRENGTH) round5(upperRate(goal).multiply(used)) else null,
        ))
    }

    /** PT-06: the exact mean over days with data, so 299.975 is not rounded up to 300. */
    private fun average(days: List<ActivityDay>, foodDay: LocalDate, weightKg: Double): BigDecimal {
        val window = CalorieGoal.activityDates(foodDay).toSet()
        val values = days.filter { it.date in window }.distinctBy { it.date }
            .mapNotNull { CalorieGoal.activityValue(it, weightKg)?.first }
        if (values.isEmpty()) return BigDecimal.ZERO
        return values.fold(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal(values.size), 10, RoundingMode.HALF_UP)
    }

    private fun oneDecimal(value: Double): String = BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).toPlainString()
    private fun cm(value: Double): String = BodyField.measureText(value)
    private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    private fun source(choice: MeasureChoice, zone: ZoneId): String = when (choice.source) {
        MeasureSource.HEALTH_CONNECT -> "Health Connect, " + DAY_MONTH.format(Instant.ofEpochMilli(choice.atEpochMs).atZone(zone))
        MeasureSource.PROFILE -> "Profile"
    }

    /** TalkBack reads "g" as "grams". */
    fun spoken(text: String): String = text.replace(Regex("(\\d) g\\b"), "$1 grams")

    fun rangeText(target: AutomaticProtein): String? = target.upperGrams?.let { "Range ${target.grams} to $it g" }

    /** PT-15: the breakdown, one item per line. */
    fun breakdown(target: AutomaticProtein, zone: ZoneId): List<GoalLine> {
        fun row(text: String, label: String, value: String, note: String? = null, details: List<String> = emptyList()) =
            GoalLine(text, null, details, spoken(text), label, value, note)
        val capped = target.weightUsedKg < target.weight.value
        val why = when {
            target.column == ProteinColumn.STRENGTH -> "strength training 2 or more days"
            target.strength == STRENGTH_ONE -> "strength training 1 day"
            target.column == ProteinColumn.ACTIVE -> "active"
            else -> "mostly sitting"
        }
        val doing = when (target.goal) {
            "lose" -> "losing weight"
            "gain" -> "gaining weight"
            "maintain" -> "maintaining weight"
            else -> "goal not set, so maintaining"
        }
        val activity = if (!target.activityDecides) null
        else if (target.activity.daysWithData < CalorieGoal.MIN_ACTIVITY_DAYS) {
            val days = "${target.activity.daysWithData} of ${CalorieGoal.ACTIVITY_DAYS} days"
            row("Not enough activity data in the last 7 days ($days), so counted as not active.",
                "Recent activity", "Not active", "Not enough data in the last 7 days ($days).")
        } else {
            val average = BigDecimal.valueOf(target.activity.averageKcal).setScale(0, RoundingMode.DOWN).toPlainString()
            row("Recent activity: $average kcal a day on average. 300 or more counts as active.",
                "Recent activity", "$average kcal a day", "300 or more counts as active.")
        }
        val stale = Instant.ofEpochMilli(target.weight.atEpochMs).atZone(zone).toLocalDate()
            .plusDays(CalorieGoal.STALE_WEIGHT_DAYS) < LocalDate.parse(target.date)
        fun footnote(text: String, details: List<String>) = GoalLine(text, null, details, spoken(text))
        val rate = oneDecimal(target.gramsPerKg)
        val used = "${oneDecimal(target.weightUsedKg)} kg"
        val today = "${target.grams} g"
        return listOfNotNull(
            row("Weight used $used", "Weight used", used, details = listOfNotNull(
                ("Your weight is ${oneDecimal(target.weight.value)} kg. For ${cm(target.height.value)} cm, protein is " +
                    "worked out on $used.").takeIf { capped })),
            row("$rate g for each kg: $why, $doing", "Protein for each kg", "$rate g",
                "$why, $doing".replaceFirstChar { it.uppercase() }),
            row("At least 1.2 g for each kg from age 65", "Minimum from age 65", "1.2 g").takeIf { target.ageRaised },
            activity,
            row("Today's target $today (rounded to 5 g)", "Today's target", today, "Rounded to 5 g"),
            rangeText(target)?.let {
                val note = "The target is the low end; more, up to the top, is also reasonable with strength training."
                row("$it. $note", "Range", "${target.grams} to ${target.upperGrams} g", note)
            },
            footnote("From: ${target.age} years, ${oneDecimal(target.weight.value)} kg (${source(target.weight, zone)}), " +
                "${cm(target.height.value)} cm (${source(target.height, zone)})", listOfNotNull(
                "Weighed more than a month ago. A newer weight gives a better estimate.".takeIf { stale })),
        )
    }

    /**
     * PT-19: the profile block's protein line. Fixed sends the typed number; Automatic sends today's target only
     * when every Health Connect kind it used is shared with Claude.
     */
    fun claudeLine(mode: String, fixedTarget: Int?, today: AutomaticProtein?, sharedKinds: Set<HealthKind>): String? =
        if (mode == CalorieGoal.AUTOMATIC) today?.takeIf { sharedKinds.containsAll(it.usedHealthKinds) }
            ?.let { "Daily protein target: ${it.grams} g (automatic estimate for today)" }
        else fixedTarget?.let { "Daily protein target: $it g" }
}
