package com.piyushdoorwar.ahaarly.core.goal

import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalorieGoalTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.parse("2026-12-21")
    private val locale = Locale.US

    private fun at(date: String) = LocalDate.parse(date).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
    private fun hc(value: Double, date: String = "2026-12-18") = MeasureChoice(value, MeasureSource.HEALTH_CONNECT, at(date))
    private fun typed(value: Double, date: String = "2026-12-01") = MeasureChoice(value, MeasureSource.PROFILE, at(date))

    private fun everyDay(active: Double? = null, steps: Long? = null) =
        CalorieGoal.activityDates(today).map { ActivityDay(it, active, steps) }

    private fun inputs(
        sex: String?, age: Int?, weight: Double?, height: Double?, goal: String?,
        activity: List<ActivityDay> = emptyList(),
    ) = GoalInputs(age?.let { today.year - it }, sex, goal, weight?.let { hc(it) }, height?.let { typed(it) }, activity)

    private fun ready(inputs: GoalInputs): AutomaticGoal =
        (CalorieGoal.compute(inputs, today) as GoalOutcome.Ready).goal

    private fun assertGoal(goal: AutomaticGoal, maintenance: Int, adjustment: Int, floorRaise: Int, credit: Int, calories: Int) {
        assertEquals("maintenance", maintenance, goal.maintenance)
        assertEquals("adjustment", adjustment, goal.adjustment)
        assertEquals("floor", floorRaise, goal.floorRaise)
        assertEquals("credit", credit, goal.credit)
        assertEquals("goal", calories, goal.calories)
        assertEquals(0, goal.calories % 10)
        assertEquals(goal.calories, CalorieGoal.breakdown(goal, zone, locale).mapNotNull { it.kcal }.sum())
    }

    private val e1 get() = inputs("male", 30, 75.0, 175.0, "lose", everyDay(active = 400.0))

    @Test fun `CG-03 round10 rounds to the nearest 10 kcal with halves up`() {
        assertEquals(2040, CalorieGoal.round10(BigDecimal("2035")))
        assertEquals(2030, CalorieGoal.round10(BigDecimal("2034.9")))
        assertEquals(2040, CalorieGoal.round10(BigDecimal("2038.5")))
        assertEquals(10, CalorieGoal.round10(BigDecimal("7.5")))
        assertEquals(110, CalorieGoal.round10(BigDecimal("105")))
        assertEquals(0, CalorieGoal.round10(BigDecimal("4.99")))
    }

    @Test fun `CG-08 E1 male 30 lose with 400 active kcal a day gives 2040`() =
        assertGoal(ready(e1), 2040, -200, 0, 200, 2040)

    @Test fun `CG-06 E2 steps only are converted by weight`() =
        assertGoal(ready(inputs("female", 35, 60.0, 160.0, "maintain", everyDay(steps = 8000))), 1520, 0, 0, 160, 1680)

    @Test fun `CG-05 E3 floor raises a lose goal to 1200 for women`() {
        val goal = ready(inputs("female", 70, 45.0, 150.0, "lose", everyDay(steps = 2000)))
        assertGoal(goal, 1050, -110, 260, 20, 1220)
    }

    @Test fun `CG-07 E4 a gain credit is 110 percent of the average, capped at 1,100 kcal`() {
        val goal = ready(inputs("male", 25, 90.0, 185.0, "gain", everyDay(active = 1200.0)))
        assertGoal(goal, 2320, 230, 0, 1100, 3650)
        assertTrue(goal.activity.capped)
    }

    @Test fun `CG-07 E10 a maintain credit is capped at 1,000 kcal`() {
        val goal = ready(inputs("male", 30, 75.0, 175.0, "maintain", everyDay(active = 1200.0)))
        assertGoal(goal, 2040, 0, 0, 1000, 3040)
        assertTrue(goal.activity.capped)
    }

    @Test fun `CG-07 E11 a gain credit below the cap from 4 of 7 days`() {
        val values = listOf(700.0, 500.0, 650.0, 550.0, null, null, null)
        val days = CalorieGoal.activityDates(today).mapIndexed { i, d -> ActivityDay(d, values[i]) }
        val goal = ready(inputs("female", 28, 55.0, 162.0, "gain", days))
        assertGoal(goal, 1510, 150, 0, 660, 2320)
        assertFalse(goal.activity.capped)
    }

    @Test fun `CG-07 E12 an unset goal gets the maintain share`() =
        assertGoal(ready(inputs("male", 30, 75.0, 175.0, null, everyDay(active = 400.0))), 2040, 0, 0, 400, 2440)

    @Test fun `CG-07 cap points for each goal`() {
        fun credit(goal: String?, average: Double) =
            ready(inputs("male", 30, 75.0, 175.0, goal, everyDay(active = average))).credit
        assertEquals(listOf(490, 500, 500), listOf(989.0, 990.0, 1020.0).map { credit("lose", it) })
        for (goal in listOf("maintain", null)) {
            assertEquals(listOf(990, 1000, 1000), listOf(994.0, 995.0, 1020.0).map { credit(goal, it) })
        }
        assertEquals(listOf(1090, 1100, 1100), listOf(995.0, 996.0, 1020.0).map { credit("gain", it) })
        // 1.10 x 950 is exactly 1,045, a half, and rounds up.
        assertEquals(1050, credit("gain", 950.0))
    }

    @Test fun `CG-07 E5 fewer than 3 days with data give no credit`() {
        val days = CalorieGoal.activityDates(today).mapIndexed { index, date ->
            ActivityDay(date, if (index < 2) 600.0 else null)
        }
        val goal = ready(e1.copy(activity = days))
        assertGoal(goal, 2040, -200, 0, 0, 1840)
        assertEquals(2, goal.activity.daysWithData)
    }

    @Test fun `CG-06 E6 one source per day and a zero total is no data`() {
        val d = CalorieGoal.activityDates(today)
        val days = listOf(
            ActivityDay(d[0], activeKcal = 500.0),
            ActivityDay(d[1], activeKcal = 300.0, steps = 12_000),
            ActivityDay(d[2], steps = 9_000),
            ActivityDay(d[3], steps = 6_000),
            ActivityDay(d[4]),
            ActivityDay(d[5]),
            ActivityDay(d[6], activeKcal = 0.0),
        )
        val goal = ready(e1.copy(activity = days))
        assertGoal(goal, 2040, -200, 0, 150, 1990)
        assertEquals(4, goal.activity.daysWithData)
        assertEquals(293.75, goal.activity.averageKcal, 1e-9)
        assertEquals(ActivityKind.MIXED, goal.activity.kind)
    }

    @Test fun `CG-01 E7 goal not set counts as maintain`() {
        val goal = ready(inputs("male", 30, 75.0, 175.0, null))
        assertGoal(goal, 2040, 0, 0, 0, 2040)
        assertEquals("Goal not set, so maintaining 0 kcal", CalorieGoal.breakdown(goal, zone, locale)[1].text)
    }

    @Test fun `CG-04 E8 female 40 lose without activity gives 1480`() =
        assertGoal(ready(inputs("female", 40, 70.0, 165.0, "lose")), 1640, -160, 0, 0, 1480)

    @Test fun `CG-05 E9 floor raises a lose goal to 1500 for men and activity still counts`() =
        assertGoal(ready(inputs("male", 60, 55.0, 160.0, "lose", everyDay(active = 300.0))), 1510, -150, 140, 150, 1650)

    @Test fun `CG-07 today is never in the average`() {
        val withToday = everyDay(active = 400.0) + ActivityDay(today, activeKcal = 2000.0)
        assertEquals(200, ready(e1.copy(activity = withToday)).credit)
    }

    @Test fun `CG-10 M1 sex not set gives no automatic goal`() {
        val outcome = CalorieGoal.compute(e1.copy(sex = null), today) as GoalOutcome.Unavailable
        assertEquals(listOf(MissingInput.SEX), outcome.missing)
        assertNull(outcome.ageIssue)
        assertEquals("Add your sex", outcome.missing.single().row)
    }

    @Test fun `CG-10 M2 birth year not set gives no automatic goal`() {
        val outcome = CalorieGoal.compute(e1.copy(birthYear = null), today) as GoalOutcome.Unavailable
        assertEquals(listOf(MissingInput.BIRTH_YEAR), outcome.missing)
    }

    @Test fun `CG-10 M3 no weight from either source gives no automatic goal`() {
        assertNull(CalorieGoal.chooseWeight(emptyList(), null))
        val outcome = CalorieGoal.compute(e1.copy(weight = null), today) as GoalOutcome.Unavailable
        assertEquals(listOf(MissingInput.WEIGHT), outcome.missing)
    }

    @Test fun `CG-13 missing rows come in birth year, sex, weight, height order`() {
        val outcome = CalorieGoal.compute(GoalInputs(null, null, null, null, null), today) as GoalOutcome.Unavailable
        assertEquals(listOf("Add your birth year", "Add your sex", "Add your weight", "Add your height"), outcome.missing.map { it.row })
    }

    @Test fun `CG-02 M4 the newer of Health Connect and Profile weight wins`() {
        val hcReading = Reading(72.0, at("2026-12-10"))
        val newer = CalorieGoal.chooseWeight(listOf(hcReading), Reading(75.0, at("2026-12-15")))!!
        assertEquals(75.0, newer.value, 0.0)
        assertEquals(MeasureSource.PROFILE, newer.source)
        val older = CalorieGoal.chooseWeight(listOf(hcReading), Reading(75.0, at("2026-12-05")))!!
        assertEquals(72.0, older.value, 0.0)
        assertEquals(MeasureSource.HEALTH_CONNECT, older.source)
    }

    @Test fun `CG-02 M5 an out of range newest record is skipped for the next one`() {
        val chosen = CalorieGoal.chooseWeight(listOf(Reading(400.0, at("2026-12-18")), Reading(74.0, at("2026-12-10"))), null)!!
        assertEquals(74.0, chosen.value, 0.0)
    }

    @Test fun `CG-02 ranges and one decimal precision`() {
        assertNull(CalorieGoal.chooseWeight(listOf(Reading(29.9, 1)), Reading(250.1, 2)))
        assertNull(CalorieGoal.chooseHeight(listOf(Reading(119.9, 1)), Reading(230.1, 2)))
        assertEquals(30.0, CalorieGoal.chooseWeight(emptyList(), Reading(30.0, 1))!!.value, 0.0)
        assertEquals(230.0, CalorieGoal.chooseHeight(emptyList(), Reading(230.0, 1))!!.value, 0.0)
        assertEquals(72.3, CalorieGoal.chooseWeight(listOf(Reading(72.3456, 1)), null)!!.value, 0.0)
        assertEquals(175.5, CalorieGoal.chooseHeight(listOf(Reading(175.46, 1)), null)!!.value, 0.0)
        val hc = CalorieGoal.chooseHeight(listOf(Reading(250.0, 5)), Reading(170.0, 1))!!
        assertEquals(MeasureSource.PROFILE, hc.source)
    }

    @Test fun `CG-09 M6 refused activity reads give credit 0 and the goal still shows`() {
        val goal = ready(e1.copy(activity = emptyList()))
        assertEquals(0, goal.credit)
        assertEquals(1840, goal.calories)
        assertEquals(0, goal.activity.daysWithData)
    }

    @Test fun `CG-10 M7 under 18 and over 100 give no goal with their messages`() {
        val young = CalorieGoal.compute(e1.copy(birthYear = today.year - 17), today) as GoalOutcome.Unavailable
        assertEquals(AgeIssue.UNDER_18, young.ageIssue)
        assertTrue(young.missing.isEmpty())
        assertEquals("Automatic goals are for adults 18 and over.", young.ageIssue!!.message)
        val old = CalorieGoal.compute(e1.copy(birthYear = 1900), today) as GoalOutcome.Unavailable
        assertEquals(AgeIssue.OVER_100, old.ageIssue)
        assertEquals("Check your birth year in Personal information.", old.ageIssue!!.message)
        assertTrue(CalorieGoal.compute(e1.copy(birthYear = today.year - 18), today) is GoalOutcome.Ready)
        assertTrue(CalorieGoal.compute(e1.copy(birthYear = today.year - 100), today) is GoalOutcome.Ready)
    }

    @Test fun `CG-01 age is the food day's year minus the birth year`() {
        assertEquals(30, CalorieGoal.age(LocalDate.parse("2026-01-01"), 1996))
        assertEquals(30, ready(e1).age)
    }

    @Test fun `CG-14 breakdown lines for E1 read as the spec and sum to the goal`() {
        val lines = CalorieGoal.breakdown(ready(e1), zone, locale)
        assertEquals(listOf(
            "Everyday needs 2,040 kcal",
            "Goal: lose weight \u2212200 kcal",
            "Recent activity +200 kcal",
            "From: 30 years, male, 75.0 kg (Health Connect, 18 Dec), 175 cm (Profile)",
        ), lines.map { it.text })
        assertEquals(listOf("Half of your 400 kcal daily average of active calories over 7 of the last 7 days"), lines[2].details)
        assertEquals("Goal: lose weight minus 200 kcal", lines[1].spoken)
        assertEquals("Recent activity plus 200 kcal", lines[2].spoken)
        assertNull(lines.last().kcal)
    }

    @Test fun `CG-14 floor, cap, steps and too few days lines`() {
        val e3 = CalorieGoal.breakdown(ready(inputs("female", 70, 45.0, 150.0, "lose", everyDay(steps = 2000))), zone, locale)
        assertEquals("Raised to the 1,200 kcal minimum +260 kcal", e3[2].text)
        assertEquals("Half of your 30 kcal daily average of steps, as calories over 7 of the last 7 days", e3[3].details[0])
        val e4 = CalorieGoal.breakdown(ready(inputs("male", 25, 90.0, 185.0, "gain", everyDay(active = 1200.0))), zone, locale)
        assertEquals("Goal: gain weight +230 kcal", e4[1].text)
        assertEquals("Capped at 1,100 kcal", e4[2].details[1])
        assertEquals("110% of your 1,200 kcal daily average of active calories over 7 of the last 7 days", e4[2].details[0])
        val e5days = CalorieGoal.activityDates(today).mapIndexed { i, d -> ActivityDay(d, if (i < 2) 600.0 else null) }
        val e5 = CalorieGoal.breakdown(ready(e1.copy(activity = e5days)), zone, locale)
        assertEquals("Recent activity 0 kcal", e5[2].text)
        assertEquals(listOf("Not enough activity data in the last 7 days (2 of 7 days)"), e5[2].details)
        val e2 = CalorieGoal.breakdown(ready(inputs("female", 35, 60.0, 160.0, "maintain", everyDay(steps = 8000))), zone, locale)
        assertEquals("Goal: maintain weight 0 kcal", e2[1].text)
    }

    @Test fun `CG-14 every worked example sums exactly to its goal`() {
        val d = CalorieGoal.activityDates(today)
        listOf(
            e1,
            inputs("female", 35, 60.0, 160.0, "maintain", everyDay(steps = 8000)),
            inputs("female", 70, 45.0, 150.0, "lose", everyDay(steps = 2000)),
            inputs("male", 25, 90.0, 185.0, "gain", everyDay(active = 1200.0)),
            e1.copy(activity = d.take(2).map { ActivityDay(it, 600.0) }),
            e1.copy(activity = listOf(ActivityDay(d[0], 500.0), ActivityDay(d[1], 300.0, 12_000), ActivityDay(d[2], steps = 9000),
                ActivityDay(d[3], steps = 6000), ActivityDay(d[6], 0.0))),
            inputs("male", 30, 75.0, 175.0, null),
            inputs("female", 40, 70.0, 165.0, "lose"),
            inputs("male", 60, 55.0, 160.0, "lose", everyDay(active = 300.0)),
        ).forEach { input ->
            val goal = ready(input)
            assertEquals(goal.calories, CalorieGoal.breakdown(goal, zone, locale).sumOf { it.kcal ?: 0 })
        }
    }

    @Test fun `CG-14 a weight more than 30 days old adds the newer weight line`() {
        val stale = ready(e1.copy(weight = hc(75.0, "2026-11-20")))
        assertTrue(CalorieGoal.weightIsStale(stale, zone))
        assertEquals(listOf("Weighed more than a month ago. A newer weight gives a better estimate."),
            CalorieGoal.breakdown(stale, zone, locale).last().details)
        assertFalse(CalorieGoal.weightIsStale(ready(e1.copy(weight = hc(75.0, "2026-11-21"))), zone))
    }

    @Test fun `CG-14 breakdown wording is neutral`() {
        val words = listOf("earn", "burn it off", "cheat", "reward")
        val text = CalorieGoal.breakdown(ready(e1), zone, locale).flatMap { listOf(it.text) + it.details }.joinToString(" ").lowercase()
        words.forEach { assertFalse(it, text.contains(it)) }
    }

    @Test fun `CG-15 estimate wording`() {
        assertTrue(CalorieGoal.ESTIMATE_TEXT.startsWith("An estimate from a standard formula and your recent activity."))
        assertTrue(CalorieGoal.ESTIMATE_TEXT.contains("not medical or dietary advice"))
    }

    @Test fun `CG-12 a stored mode wins, otherwise Fixed with a target and Automatic without`() {
        assertEquals(CalorieGoal.FIXED, CalorieGoal.resolvedMode(null, 2000))
        assertEquals(CalorieGoal.AUTOMATIC, CalorieGoal.resolvedMode(null, null))
        assertEquals(CalorieGoal.AUTOMATIC, CalorieGoal.resolvedMode(CalorieGoal.AUTOMATIC, 2000))
        assertEquals(CalorieGoal.FIXED, CalorieGoal.resolvedMode(CalorieGoal.FIXED, null))
        assertEquals(CalorieGoal.FIXED, CalorieGoal.resolvedMode("unknown", 2000))
        // CG-11, CG-12: one mode for both; a matching pair is a choice, anything else is not.
        assertEquals(CalorieGoal.AUTOMATIC, CalorieGoal.sharedMode("automatic", "automatic", 2000, 90))
        assertEquals(CalorieGoal.FIXED, CalorieGoal.sharedMode("fixed", "automatic", 2000, null))
        assertEquals(CalorieGoal.AUTOMATIC, CalorieGoal.sharedMode("fixed", null, null, null))
    }

    @Test fun `CG-12 switching to Fixed fills the last Fixed number, else today's goal, else nothing`() {
        assertEquals(2100, CalorieGoal.fixedValueOnSwitch(2100, 1940))
        assertEquals(1940, CalorieGoal.fixedValueOnSwitch(null, 1940))
        assertNull(CalorieGoal.fixedValueOnSwitch(null, null))
    }

    @Test fun `CG-18 automatic line only when every Health Connect kind it used is shared`() {
        val goal = ready(e1)
        assertEquals(setOf(HealthKind.WEIGHT, HealthKind.ACTIVE_CALORIES), goal.usedHealthKinds)
        assertNull(CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, 2000, goal, setOf(HealthKind.ACTIVE_CALORIES)))
        assertEquals("Daily calorie target: 2040 kcal (automatic estimate for today)",
            CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, 2000, goal, setOf(HealthKind.WEIGHT, HealthKind.ACTIVE_CALORIES)))
        val profileOnly = ready(e1.copy(weight = typed(75.0), activity = emptyList()))
        assertEquals(emptySet<HealthKind>(), profileOnly.usedHealthKinds)
        assertEquals("Daily calorie target: 1840 kcal (automatic estimate for today)",
            CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, null, profileOnly, emptySet()))
        assertEquals("Daily calorie target: 2000 kcal", CalorieGoal.claudeLine(CalorieGoal.FIXED, 2000, goal, emptySet()))
        assertNull(CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, 2000, null, HealthKind.entries.toSet()))
    }

    @Test fun `CG-14 today text`() {
        assertEquals("Today: 2,040 kcal", CalorieGoal.todayText(ready(e1), locale))
    }

    @Test fun `CG-14 TalkBack reads 110 percent`() =
        assertEquals("110 percent of your average", CalorieGoal.spoken("110% of your average"))

    @Test fun `CG-09c a goal stored before the new shares reads as the earlier shares`() {
        val now = ready(e1)
        assertEquals(CalorieGoal.SHARES, now.shares)
        val json = kotlinx.serialization.json.Json.encodeToString(AutomaticGoal.serializer(), now)
        assertEquals(now, kotlinx.serialization.json.Json.decodeFromString(AutomaticGoal.serializer(), json))
        val old = kotlinx.serialization.json.Json.encodeToString(AutomaticGoal.serializer(), now.copy(shares = 1))
        assertFalse("shares" in old)
        assertEquals(1, kotlinx.serialization.json.Json.decodeFromString(AutomaticGoal.serializer(), old).shares)
    }

    @Test fun `CG-09c CG-14 a goal kept from the earlier shares is described by them`() {
        val old = ready(inputs("male", 30, 75.0, 175.0, "maintain", everyDay(active = 1200.0)))
            .let { it.copy(shares = 1, credit = 500, activity = it.activity.copy(capped = true)) }
        val text = CalorieGoal.breakdown(old, zone, locale).flatMap { it.details }
        assertTrue(text.any { it.startsWith("Half of your 1,200 kcal") })
        assertTrue("Capped at 500 kcal" in text)
        val lose = CalorieGoal.breakdown(ready(e1).copy(shares = 1), zone, locale).flatMap { it.details }
        assertTrue(lose.any { it.startsWith("A quarter of your 400 kcal") })
    }
}
