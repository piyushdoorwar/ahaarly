package com.piyushdoorwar.ahaarly.core.goal

import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Black-box acceptance tests for spec 41 (automatic daily calorie goal), written by the tester from
 * the spec and the public signatures only. Every number below is worked out by hand from the spec.
 */
class CalorieGoalAcceptanceTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 21)
    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val locale: Locale = Locale.ENGLISH

    private fun ms(date: LocalDate): Long = date.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun hc(value: Double, date: LocalDate = today.minusDays(3)) = MeasureChoice(value, MeasureSource.HEALTH_CONNECT, ms(date))
    private fun prof(value: Double, date: LocalDate = today.minusDays(20)) = MeasureChoice(value, MeasureSource.PROFILE, ms(date))

    /** The 7 completed food days before [today], newest first (day 1 = yesterday). */
    private fun day(n: Int): LocalDate = today.minusDays(n.toLong())
    private fun everyDay(active: Double? = null, steps: Long? = null) = (1..7).map { ActivityDay(day(it), active, steps) }

    private fun inputs(
        sex: String?,
        age: Int?,
        kg: Double?,
        cm: Double?,
        goal: String?,
        activity: List<ActivityDay> = emptyList(),
        weightSource: MeasureSource = MeasureSource.HEALTH_CONNECT,
    ) = GoalInputs(
        birthYear = age?.let { today.year - it },
        sex = sex,
        goal = goal,
        weight = kg?.let { if (weightSource == MeasureSource.HEALTH_CONNECT) hc(it) else prof(it) },
        height = cm?.let { prof(it) },
        activity = activity,
    )

    private fun ready(i: GoalInputs): AutomaticGoal {
        val out = CalorieGoal.compute(i, today)
        assertTrue("expected Ready, got $out", out is GoalOutcome.Ready)
        return (out as GoalOutcome.Ready).goal
    }

    private fun unavailable(i: GoalInputs): GoalOutcome.Unavailable {
        val out = CalorieGoal.compute(i, today)
        assertTrue("expected Unavailable, got $out", out is GoalOutcome.Unavailable)
        return out as GoalOutcome.Unavailable
    }

    private fun check(g: AutomaticGoal, maintenance: Int, adjustment: Int, floorRaise: Int, credit: Int, calories: Int) {
        assertEquals("maintenance", maintenance, g.maintenance)
        assertEquals("adjustment", adjustment, g.adjustment)
        assertEquals("floorRaise", floorRaise, g.floorRaise)
        assertEquals("credit", credit, g.credit)
        assertEquals("calories", calories, g.calories)
        assertEquals("goal is a multiple of 10", 0, g.calories % 10)
    }

    private val e1 get() = inputs("male", 30, 75.0, 175.0, "lose", everyDay(active = 400.0))
    private val e2 get() = inputs("female", 35, 60.0, 160.0, "maintain", everyDay(steps = 8000))
    private val e3 get() = inputs("female", 70, 45.0, 150.0, "lose", everyDay(steps = 2000))
    private val e4 get() = inputs("male", 25, 90.0, 185.0, "gain", everyDay(active = 1200.0))
    private val e5 get() = inputs("male", 30, 75.0, 175.0, "lose", listOf(ActivityDay(day(1), 600.0), ActivityDay(day(4), 600.0)))
    private val e6 get() = inputs(
        "male", 30, 75.0, 175.0, "lose",
        listOf(
            ActivityDay(day(1), activeKcal = 500.0),
            ActivityDay(day(2), activeKcal = 300.0, steps = 12_000),
            ActivityDay(day(3), steps = 9_000),
            ActivityDay(day(4), steps = 6_000),
            ActivityDay(day(7), activeKcal = 0.0),
        ),
    )
    private val e7 get() = inputs("male", 30, 75.0, 175.0, null, weightSource = MeasureSource.PROFILE)
    private val e8 get() = inputs("female", 40, 70.0, 165.0, "lose")
    private val e9 get() = inputs("male", 60, 55.0, 160.0, "lose", everyDay(active = 300.0))
    private val e10 get() = e1.copy(goal = "maintain", activity = everyDay(active = 1200.0))
    private val e11 get() = inputs(
        "female", 28, 55.0, 162.0, "gain",
        listOf(ActivityDay(day(1), 700.0), ActivityDay(day(3), 500.0), ActivityDay(day(5), 650.0), ActivityDay(day(7), 550.0)),
    )
    private val e12 get() = e1.copy(goal = null)
    private val all get() = mapOf(
        "E1" to e1, "E2" to e2, "E3" to e3, "E4" to e4, "E5" to e5, "E6" to e6, "E7" to e7, "E8" to e8, "E9" to e9,
        "E10" to e10, "E11" to e11, "E12" to e12,
    )
    private val expected = mapOf(
        "E1" to 1940, "E2" to 1600, "E3" to 1210, "E4" to 3050, "E5" to 1840, "E6" to 1910, "E7" to 2040, "E8" to 1480, "E9" to 1580,
        "E10" to 2540, "E11" to 1960, "E12" to 2240,
    )

    // ---- Worked examples (CG-01..CG-08) ----

    @Test fun `CG-08 E1 male lose with 400 active kcal a day is 1940`() = check(ready(e1), 2040, -200, 0, 100, 1940)
    @Test fun `CG-06 CG-07 E2 steps only, maintain share 50 percent, gives 1600`() = check(ready(e2), 1520, 0, 0, 80, 1600)
    @Test fun `CG-05 E3 floor raises 940 to 1200 for a woman and credit still adds`() = check(ready(e3), 1050, -110, 260, 10, 1210)
    @Test fun `CG-07 E4 gain credit 600 is capped at 500, goal 3050`() = check(ready(e4), 2320, 230, 0, 500, 3050)
    @Test fun `CG-07 E10 maintain credit 600 is capped at 500, goal 2540`() = check(ready(e10), 2040, 0, 0, 500, 2540)
    @Test fun `CG-07 E11 gain 4 of 7 days mean 600 gives 300 below the cap, goal 1960`() = check(ready(e11), 1510, 150, 0, 300, 1960)
    @Test fun `CG-07 E12 goal not set uses the maintain share, goal 2240`() = check(ready(e12), 2040, 0, 0, 200, 2240)
    @Test fun `CG-07 E5 two days of data give no credit`() = check(ready(e5), 2040, -200, 0, 0, 1840)
    @Test fun `CG-06 E6 one source per day, active zero is no data, mean of four days`() = check(ready(e6), 2040, -200, 0, 70, 1910)
    @Test fun `CG-01 E7 goal not set counts as maintain`() = check(ready(e7), 2040, 0, 0, 0, 2040)
    @Test fun `CG-04 E8 female lose with no activity is 1480`() = check(ready(e8), 1640, -160, 0, 0, 1480)
    @Test fun `CG-05 E9 male floor 1500 then credit 75 rounds to 80`() = check(ready(e9), 1510, -150, 140, 80, 1580)

    @Test fun `CG-07 E6 activity summary counts four days and mixed sources`() {
        val a = ready(e6).activity
        assertEquals(4, a.daysWithData)
        assertEquals(293.75, a.averageKcal, 0.001)
        assertEquals(ActivityKind.MIXED, a.kind)
        assertFalse(a.capped)
    }

    @Test fun `CG-07 E4 summary marks the credit as capped`() {
        val a = ready(e4).activity
        assertTrue(a.capped)
        assertEquals(7, a.daysWithData)
        assertEquals(ActivityKind.ACTIVE_CALORIES, a.kind)
    }

    @Test fun `CG-06 E2 summary is steps`() = assertEquals(ActivityKind.STEPS, ready(e2).activity.kind)

    @Test fun `CG-07 E10 summary is capped, E11 is not`() {
        assertTrue(ready(e10).activity.capped)
        val a = ready(e11).activity
        assertFalse(a.capped)
        assertEquals(4, a.daysWithData)
        assertEquals(600.0, a.averageKcal, 0.001)
    }

    @Test fun `CG-07 E1 and E12 differ only in the goal, plus 100 against plus 200`() {
        assertEquals(100, ready(e1).credit)
        assertEquals(200, ready(e12).credit)
        assertEquals(1940, ready(e1).calories)
        assertEquals(2240, ready(e12).calories)
    }

    // ---- CG-01 inputs and age ----

    @Test fun `CG-01 age is calendar year of the food day minus birth year`() {
        assertEquals(30, CalorieGoal.age(LocalDate.of(2026, 1, 1), 1996))
        assertEquals(30, CalorieGoal.age(LocalDate.of(2026, 12, 31), 1996))
        assertEquals(31, CalorieGoal.age(LocalDate.of(2027, 1, 1), 1996))
    }

    @Test fun `CG-01 unknown goal value is not treated as lose or gain`() {
        val g = ready(inputs("male", 30, 75.0, 175.0, "bulk"))
        assertEquals(0, g.adjustment)
        assertEquals(2040, g.calories)
    }

    @Test fun `CG-01 gain adds the adjustment`() {
        val g = ready(inputs("male", 30, 75.0, 175.0, "gain"))
        assertEquals(200, g.adjustment)
        assertEquals(2240, g.calories)
    }

    // ---- CG-03 round10 ----

    @Test fun `CG-03 round10 halves up and spec examples`() {
        assertEquals(2040, CalorieGoal.round10(BigDecimal("2035")))
        assertEquals(2030, CalorieGoal.round10(BigDecimal("2034.9")))
        assertEquals(2030, CalorieGoal.round10(BigDecimal("2025")))
        assertEquals(10, CalorieGoal.round10(BigDecimal("5")))
        assertEquals(0, CalorieGoal.round10(BigDecimal("4.9999")))
        assertEquals(10, CalorieGoal.round10(BigDecimal("7.5")))
        assertEquals(70, CalorieGoal.round10(BigDecimal("73.4375")))
        assertEquals(0, CalorieGoal.round10(BigDecimal.ZERO))
        assertEquals(2040, CalorieGoal.round10(BigDecimal("2038.5")))
        assertEquals(1520, CalorieGoal.round10(BigDecimal("1516.8")))
    }

    @Test fun `CG-04 adjustment of a maintenance ending in 50 rounds half up`() {
        // E3: maintenance 1050, 10% = 105 -> 110.
        assertEquals(-110, ready(e3).adjustment)
    }

    // ---- CG-02 weight and height sources ----

    private val dec10 = LocalDate.of(2026, 12, 10)
    private val dec15 = LocalDate.of(2026, 12, 15)
    private val dec5 = LocalDate.of(2026, 12, 5)

    @Test fun `CG-02 M4 newer profile weight wins`() {
        val c = CalorieGoal.chooseWeight(listOf(Reading(72.0, ms(dec10))), Reading(75.0, ms(dec15)))!!
        assertEquals(75.0, c.value, 0.0)
        assertEquals(MeasureSource.PROFILE, c.source)
        assertEquals(ms(dec15), c.atEpochMs)
    }

    @Test fun `CG-02 M4 newer Health Connect weight wins`() {
        val c = CalorieGoal.chooseWeight(listOf(Reading(72.0, ms(dec10))), Reading(75.0, ms(dec5)))!!
        assertEquals(72.0, c.value, 0.0)
        assertEquals(MeasureSource.HEALTH_CONNECT, c.source)
    }

    @Test fun `CG-02 M5 out-of-range newest Health Connect weight falls back to older record`() {
        val c = CalorieGoal.chooseWeight(listOf(Reading(400.0, ms(dec15)), Reading(74.0, ms(dec10))), null)!!
        assertEquals(74.0, c.value, 0.0)
        assertEquals(MeasureSource.HEALTH_CONNECT, c.source)
    }

    @Test fun `CG-02 newest Health Connect record is used regardless of list order`() {
        val c = CalorieGoal.chooseWeight(listOf(Reading(70.0, ms(dec5)), Reading(71.0, ms(dec15)), Reading(72.0, ms(dec10))), null)!!
        assertEquals(71.0, c.value, 0.0)
    }

    @Test fun `CG-02 weight bounds 30 and 250 are used`() {
        assertEquals(30.0, CalorieGoal.chooseWeight(listOf(Reading(30.0, ms(dec10))), null)!!.value, 0.0)
        assertEquals(250.0, CalorieGoal.chooseWeight(listOf(Reading(250.0, ms(dec10))), null)!!.value, 0.0)
        assertEquals(30.0, CalorieGoal.chooseWeight(emptyList(), Reading(30.0, ms(dec10)))!!.value, 0.0)
        assertEquals(250.0, CalorieGoal.chooseWeight(emptyList(), Reading(250.0, ms(dec10)))!!.value, 0.0)
    }

    @Test fun `CG-02 weight 29_9 and 250_1 are skipped and the next source is tried`() {
        val a = CalorieGoal.chooseWeight(listOf(Reading(29.9, ms(dec15))), Reading(70.0, ms(dec5)))!!
        assertEquals(70.0, a.value, 0.0)
        assertEquals(MeasureSource.PROFILE, a.source)
        val b = CalorieGoal.chooseWeight(listOf(Reading(68.0, ms(dec5))), Reading(250.1, ms(dec15)))!!
        assertEquals(68.0, b.value, 0.0)
        assertEquals(MeasureSource.HEALTH_CONNECT, b.source)
        assertNull(CalorieGoal.chooseWeight(listOf(Reading(29.9, ms(dec15))), Reading(250.1, ms(dec10))))
    }

    @Test fun `CG-02 height bounds 120 and 230 are used, 119_9 and 230_1 are not`() {
        assertEquals(120.0, CalorieGoal.chooseHeight(listOf(Reading(120.0, ms(dec10))), null)!!.value, 0.0)
        assertEquals(230.0, CalorieGoal.chooseHeight(emptyList(), Reading(230.0, ms(dec10)))!!.value, 0.0)
        assertNull(CalorieGoal.chooseHeight(listOf(Reading(119.9, ms(dec10))), Reading(230.1, ms(dec15))))
        val c = CalorieGoal.chooseHeight(listOf(Reading(230.1, ms(dec15))), Reading(175.0, ms(dec5)))!!
        assertEquals(175.0, c.value, 0.0)
        assertEquals(MeasureSource.PROFILE, c.source)
    }

    @Test fun `CG-02 no source at all gives null`() {
        assertNull(CalorieGoal.chooseWeight(emptyList(), null))
        assertNull(CalorieGoal.chooseHeight(emptyList(), null))
    }

    @Test fun `CG-02 a non-number reading is not used and the next source is tried`() {
        val a = CalorieGoal.chooseWeight(listOf(Reading(Double.NaN, ms(dec15))), Reading(70.0, ms(dec5)))
        assertEquals(70.0, a!!.value, 0.0)
        val b = CalorieGoal.chooseHeight(listOf(Reading(Double.POSITIVE_INFINITY, ms(dec15))), Reading(175.0, ms(dec5)))
        assertEquals(175.0, b!!.value, 0.0)
        assertNull(CalorieGoal.chooseWeight(emptyList(), Reading(Double.NaN, ms(dec5))))
    }

    @Test fun `CG-02 weight is used to one decimal`() {
        val c = CalorieGoal.chooseWeight(listOf(Reading(75.04, ms(dec10))), null)!!
        assertEquals(75.0, c.value, 1e-9)
    }

    @Test fun `CG-02 same timestamp on Health Connect and Profile still gives a weight`() {
        val c = CalorieGoal.chooseWeight(listOf(Reading(72.0, ms(dec10))), Reading(75.0, ms(dec10)))
        assertNotNull(c)
        assertTrue(c!!.value == 72.0 || c.value == 75.0)
    }

    // ---- CG-06 / CG-07 activity ----

    @Test fun `CG-06 activity window is the 7 completed days before today`() {
        val dates = CalorieGoal.activityDates(today)
        assertEquals(7, dates.size)
        assertEquals((1..7).map { day(it) }.toSet(), dates.toSet())
        assertFalse(today in dates)
    }

    @Test fun `CG-07 today's activity is never in the average`() {
        val withToday = e1.copy(activity = everyDay(active = 400.0) + ActivityDay(today, 5000.0))
        assertEquals(1940, ready(withToday).calories)
        // Today alone plus two completed days is still fewer than 3 days.
        val onlyTwo = e1.copy(activity = listOf(ActivityDay(today, 800.0), ActivityDay(day(1), 800.0), ActivityDay(day(2), 800.0)))
        assertEquals(0, ready(onlyTwo).credit)
    }

    @Test fun `CG-07 a day older than 7 completed days is ignored`() {
        val i = e1.copy(activity = listOf(ActivityDay(day(1), 400.0), ActivityDay(day(2), 400.0), ActivityDay(day(8), 400.0)))
        assertEquals(0, ready(i).credit)
    }

    @Test fun `CG-07 exactly 3 days of data give a credit, mean over those days`() {
        val i = e1.copy(activity = listOf(ActivityDay(day(1), 400.0), ActivityDay(day(3), 400.0), ActivityDay(day(7), 400.0)))
        val g = ready(i)
        assertEquals(100, g.credit)
        assertEquals(3, g.activity.daysWithData)
    }

    @Test fun `CG-07 exactly 2 days of data give no credit`() {
        val g = ready(e1.copy(activity = listOf(ActivityDay(day(1), 900.0), ActivityDay(day(2), 900.0))))
        assertEquals(0, g.credit)
        assertEquals(1840, g.calories)
    }

    @Test fun `CG-07 average 1000 gives exactly 250`() = assertEquals(250, ready(e1.copy(activity = everyDay(active = 1000.0))).credit)

    @Test fun `CG-07 average 1020 rounds to 260 and is capped at 250`() {
        val g = ready(e1.copy(activity = everyDay(active = 1020.0)))
        assertEquals(250, g.credit)
        assertTrue(g.activity.capped)
    }

    @Test fun `CG-07 average 980 gives 245 rounded half up to 250`() = assertEquals(250, ready(e1.copy(activity = everyDay(active = 980.0))).credit)

    @Test fun `CG-07 average 960 gives 240`() {
        val g = ready(e1.copy(activity = everyDay(active = 960.0)))
        assertEquals(240, g.credit)
        assertFalse(g.activity.capped)
    }

    private fun creditFor(goal: String?, average: Double): AutomaticGoal = ready(e1.copy(goal = goal, activity = everyDay(active = average)))

    @Test fun `CG-07 lose cap points 960, 980, 1020 give 240, 250, 250`() {
        assertEquals(240, creditFor("lose", 960.0).credit)
        assertFalse(creditFor("lose", 960.0).activity.capped)
        assertEquals(250, creditFor("lose", 980.0).credit)
        assertEquals(250, creditFor("lose", 1020.0).credit)
        assertTrue(creditFor("lose", 1020.0).activity.capped)
        assertEquals(250, creditFor("lose", 5000.0).credit)
    }

    @Test fun `CG-07 maintain cap points 960, 990, 1020 give 480, 500, 500`() {
        assertEquals(480, creditFor("maintain", 960.0).credit)
        assertFalse(creditFor("maintain", 960.0).activity.capped)
        assertEquals(500, creditFor("maintain", 990.0).credit)
        assertEquals(500, creditFor("maintain", 1020.0).credit)
        assertTrue(creditFor("maintain", 1020.0).activity.capped)
        assertEquals(490, creditFor("maintain", 980.0).credit)
        assertEquals(500, creditFor("maintain", 5000.0).credit)
    }

    @Test fun `CG-07 gain cap points 960, 990, 1020 give 480, 500, 500`() {
        assertEquals(480, creditFor("gain", 960.0).credit)
        assertEquals(500, creditFor("gain", 990.0).credit)
        assertEquals(500, creditFor("gain", 1020.0).credit)
        assertTrue(creditFor("gain", 1020.0).activity.capped)
    }

    @Test fun `CG-07 goal not set cap points 960, 990, 1020 give 480, 500, 500`() {
        assertEquals(480, creditFor(null, 960.0).credit)
        assertEquals(500, creditFor(null, 990.0).credit)
        assertEquals(500, creditFor(null, 1020.0).credit)
    }

    @Test fun `CG-07 the share rounds half up for maintain too, 45 becomes 50`() =
        assertEquals(50, creditFor("maintain", 90.0).credit)

    @Test fun `CG-07 too few days give 0 for every goal`() {
        for (goal in listOf("lose", "maintain", "gain", null)) {
            val g = ready(e5.copy(goal = goal))
            assertEquals("$goal", 0, g.credit)
        }
    }

    @Test fun `CG-07 CG-09 changing only the goal changes the share and the cap at once`() {
        val lose = ready(e1)
        val maintain = ready(e1.copy(goal = "maintain"))
        val gain = ready(e1.copy(goal = "gain"))
        assertEquals(listOf(100, 200, 200), listOf(lose.credit, maintain.credit, gain.credit))
        assertEquals(listOf(1940, 2240, 2440), listOf(lose.calories, maintain.calories, gain.calories))
        val heavyLose = creditFor("lose", 1200.0)
        val heavyGain = creditFor("gain", 1200.0)
        assertEquals(250, heavyLose.credit)
        assertEquals(500, heavyGain.credit)
    }

    @Test fun `CG-07 creditShare and creditCap by goal`() {
        assertEquals(0, CalorieGoal.creditShare("lose").compareTo(BigDecimal("0.25")))
        for (g in listOf("maintain", "gain", null)) {
            assertEquals("$g", 0, CalorieGoal.creditShare(g).compareTo(BigDecimal("0.50")))
            assertEquals("$g", 500, CalorieGoal.creditCap(g))
        }
        assertEquals(250, CalorieGoal.creditCap("lose"))
    }

    @Test fun `CG-07 activity takes the goal, and no goal counts as maintain`() {
        val days = everyDay(active = 1200.0)
        assertEquals(250, CalorieGoal.activity(days, today, 75.0, "lose").second)
        assertEquals(500, CalorieGoal.activity(days, today, 75.0, "gain").second)
        assertEquals(500, CalorieGoal.activity(days, today, 75.0, "maintain").second)
        assertEquals(500, CalorieGoal.activity(days, today, 75.0).second)
        assertEquals(200, CalorieGoal.activity(everyDay(active = 400.0), today, 75.0).second)
        assertTrue(CalorieGoal.activity(days, today, 75.0, "lose").first.capped)
    }

    @Test fun `CG-07 unknown goal value gets the same share as its adjustment, maintain`() {
        // Spec gap: CG-01 lists lose, maintain, gain and unset only. An unknown value gets adjustment 0 (maintain);
        // this checks the credit is consistent with that, never lose's share.
        val g = ready(e1.copy(goal = "bulk"))
        assertEquals(0, g.adjustment)
        assertEquals(200, g.credit)
    }

    @Test fun `CG-06 zero active falls back to steps, zero both is no data`() {
        val i = e1.copy(
            activity = listOf(
                ActivityDay(day(1), activeKcal = 0.0, steps = 12_000), // 300
                ActivityDay(day(2), activeKcal = 0.0, steps = 12_000), // 300
                ActivityDay(day(3), activeKcal = 0.0, steps = 0),       // no data
                ActivityDay(day(4), activeKcal = null, steps = 0),      // no data
            ),
        )
        val g = ready(i)
        assertEquals(2, g.activity.daysWithData)
        assertEquals(0, g.credit)
    }

    @Test fun `CG-06 active and steps on the same day use active only`() {
        val i = e1.copy(activity = everyDay(active = 200.0, steps = 20_000))
        val g = ready(i)
        assertEquals(50, g.credit)
        assertEquals(ActivityKind.ACTIVE_CALORIES, g.activity.kind)
    }

    @Test fun `CG-06 steps convert with the chosen weight`() {
        // 90 kg, 10,000 steps -> 300 kcal; maintain 50% -> 150; lose 25% -> 75 -> 80.
        val i = inputs("male", 30, 90.0, 175.0, "maintain", everyDay(steps = 10_000))
        assertEquals(150, ready(i).credit)
        assertEquals(80, ready(i.copy(goal = "lose")).credit)
    }

    @Test fun `CG-06 negative active calories count as no data`() {
        val i = e1.copy(activity = everyDay(active = -100.0))
        val g = ready(i)
        assertEquals(0, g.credit)
        assertEquals(0, g.activity.daysWithData)
    }

    @Test fun `CG-06 no activity data at all is fine`() {
        val g = ready(e1.copy(activity = emptyList()))
        assertEquals(0, g.credit)
        assertEquals(ActivityKind.NONE, g.activity.kind)
    }

    // ---- CG-05 floor ----

    @Test fun `CG-05 floor applies to maintain and gain too, never below floor`() {
        // female, 100, 30 kg, 120 cm: resting 300+750-500-161=389 -> 466.8 -> 470; gain +50 = 520 -> 1200.
        val g = ready(inputs("female", 100, 30.0, 120.0, "gain"))
        assertEquals(470, g.maintenance)
        assertEquals(50, g.adjustment)
        assertEquals(680, g.floorRaise)
        assertEquals(1200, g.calories)
        val m = ready(inputs("female", 100, 30.0, 120.0, null))
        assertEquals(1200, m.calories)
    }

    @Test fun `CG-05 planned exactly at the floor is not raised`() {
        // male maintenance must equal 1500: resting 1250 -> 1500. 10*w + 6.25*h - 5*a + 5 = 1250 with w=50, h=160, a=55: 500+1000-275+5=1230. a=51: 1250.
        val g = ready(inputs("male", 51, 50.0, 160.0, "maintain"))
        assertEquals(1500, g.maintenance)
        assertEquals(0, g.floorRaise)
        assertEquals(1500, g.calories)
    }

    // ---- CG-10 missing inputs and M1..M7 ----

    @Test fun `CG-10 M1 sex not set gives no goal`() = assertEquals(listOf(MissingInput.SEX), unavailable(e1.copy(sex = null)).missing)
    @Test fun `CG-10 M1 blank sex gives no goal`() = assertTrue(MissingInput.SEX in unavailable(e1.copy(sex = "")).missing)
    @Test fun `CG-10 unknown sex value is not guessed`() = assertTrue(MissingInput.SEX in unavailable(e1.copy(sex = "other")).missing)

    @Test fun `CG-10 sex in other casing`() {
        // Spec gap: Profile stores female or male; a capitalised value is either accepted as male or reported missing, never guessed as female.
        when (val out = CalorieGoal.compute(e1.copy(sex = "Male"), today)) {
            is GoalOutcome.Ready -> assertEquals(1940, out.goal.calories)
            is GoalOutcome.Unavailable -> assertTrue(MissingInput.SEX in out.missing)
        }
    }

    @Test fun `CG-10 M2 birth year not set gives no goal`() = assertEquals(listOf(MissingInput.BIRTH_YEAR), unavailable(e1.copy(birthYear = null)).missing)
    @Test fun `CG-10 M3 no weight gives no goal`() = assertEquals(listOf(MissingInput.WEIGHT), unavailable(e1.copy(weight = null)).missing)
    @Test fun `CG-10 no height gives no goal`() = assertEquals(listOf(MissingInput.HEIGHT), unavailable(e1.copy(height = null)).missing)

    @Test fun `CG-10 everything missing lists four rows in order`() {
        val u = unavailable(GoalInputs(null, null, null, null, null))
        assertEquals(listOf(MissingInput.BIRTH_YEAR, MissingInput.SEX, MissingInput.WEIGHT, MissingInput.HEIGHT), u.missing)
        assertEquals(listOf("Add your birth year", "Add your sex", "Add your weight", "Add your height"), u.missing.map { it.row })
    }

    @Test fun `CG-10 M7 age 17 gives no goal with the adults message`() {
        val u = unavailable(inputs("male", 17, 75.0, 175.0, "lose"))
        assertEquals(AgeIssue.UNDER_18, u.ageIssue)
        assertEquals("Automatic goals are for adults 18 and over.", u.ageIssue!!.message)
    }

    @Test fun `CG-10 age 18 and age 100 give a goal`() {
        assertEquals(18, ready(inputs("male", 18, 75.0, 175.0, "lose")).age)
        assertEquals(100, ready(inputs("male", 100, 75.0, 175.0, "lose")).age)
    }

    @Test fun `CG-10 M7 age 101 and birth year 1900 ask to check the birth year`() {
        assertEquals(AgeIssue.OVER_100, unavailable(inputs("male", 101, 75.0, 175.0, "lose")).ageIssue)
        val u = unavailable(e1.copy(birthYear = 1900))
        assertEquals(AgeIssue.OVER_100, u.ageIssue)
        assertEquals("Check your birth year in Personal information.", u.ageIssue!!.message)
    }

    @Test fun `CG-10 birth year in the future gives no goal`() {
        val u = unavailable(e1.copy(birthYear = 2030))
        assertEquals(AgeIssue.UNDER_18, u.ageIssue)
    }

    @Test fun `CG-10 M6 activity never required`() = assertEquals(2040, ready(e1.copy(activity = emptyList(), goal = null)).calories)

    // ---- CG-14 breakdown ----

    @Test fun `CG-14 breakdown lines sum exactly to the goal for E1 to E12`() {
        for ((id, i) in all) {
            val g = ready(i)
            assertEquals("$id goal", expected[id], g.calories)
            val lines = CalorieGoal.breakdown(g, zone, locale)
            assertEquals("$id sum", g.calories, lines.mapNotNull { it.kcal }.sum())
            assertTrue("$id every line has text", lines.all { it.text.isNotBlank() })
        }
    }

    private fun lines(i: GoalInputs) = CalorieGoal.breakdown(ready(i), zone, locale)
    private fun texts(i: GoalInputs) = lines(i).flatMap { listOf(it.text) + it.details }

    @Test fun `CG-14 E1 breakdown has needs, lose, activity lines`() {
        val l = lines(e1)
        assertEquals(listOf(2040, -200, 100), l.mapNotNull { it.kcal })
        assertTrue(l[0].text.contains("Everyday needs"))
        assertTrue(l[0].text.contains("2,040"))
        assertTrue(l[1].text.contains("Goal: lose weight"))
        assertTrue(l.any { it.text.contains("Recent activity") })
        val all = texts(e1)
        assertTrue(all.toString(), all.any { it.contains("A quarter of your 400 kcal daily average of active calories over 7 of the last 7 days") })
        assertFalse(all.any { it.contains("Raised to") })
    }

    @Test fun `CG-14 E1 From line names source and date`() {
        val all = texts(e1.copy(weight = MeasureChoice(75.0, MeasureSource.HEALTH_CONNECT, ms(LocalDate.of(2026, 12, 18)))))
        assertTrue(all.toString(), all.any { it.contains("From: 30 years, male, 75.0 kg (Health Connect, 18 Dec), 175 cm (Profile)") })
    }

    @Test fun `CG-14 spoken lines say minus and plus`() {
        val l = lines(e1)
        val goalLine = l.first { it.kcal == -200 }
        assertTrue(goalLine.spoken, goalLine.spoken.contains("minus"))
        assertFalse(goalLine.spoken.contains("\u2212"))
        val act = l.first { it.kcal == 100 }
        assertTrue(act.spoken, act.spoken.contains("plus"))
    }

    @Test fun `CG-14 gain and maintain and unset goal wording`() {
        assertTrue(texts(e4).toString(), texts(e4).any { it.contains("Goal: gain weight") && it.contains("+230") })
        assertTrue(texts(e2).toString(), texts(e2).any { it.contains("Goal: maintain weight") && it.contains("0 kcal") })
        assertTrue(texts(e7).toString(), texts(e7).any { it.contains("Goal not set, so maintaining") })
    }

    @Test fun `CG-14 floor line only when floor applied`() {
        assertTrue(texts(e3).toString(), texts(e3).any { it.contains("Raised to the 1,200 kcal minimum") && it.contains("+260") })
        assertTrue(texts(e9).toString(), texts(e9).any { it.contains("Raised to the 1,500 kcal minimum") && it.contains("+140") })
        assertFalse(texts(e8).any { it.contains("Raised to") })
    }

    @Test fun `CG-14 sub-lines for steps, mixed, cap and too few days`() {
        assertTrue(texts(e2).toString(), texts(e2).any { it.contains("of steps, as calories") })
        assertTrue(texts(e6).toString(), texts(e6).any { it.contains("from active calories and steps") })
        assertTrue(texts(e4).toString(), texts(e4).any { it.contains("Capped at 500 kcal") })
        assertFalse(texts(e4).toString(), texts(e4).any { it.contains("Capped at 250 kcal") })
        assertTrue(texts(e5).toString(), texts(e5).any { it.contains("Not enough activity data in the last 7 days (2 of 7 days)") })
        val e5act = lines(e5).first { it.text.contains("Recent activity") }
        assertEquals(0, e5act.kcal)
    }

    @Test fun `CG-14 sub-line says A quarter for lose and Half for maintain, gain and unset`() {
        assertFalse(texts(e1).toString(), texts(e1).any { it.contains("Half of your") })
        assertTrue(texts(e2).toString(), texts(e2).any { it.contains("Half of your 160 kcal daily average") && it.contains("of steps, as calories") })
        assertFalse(texts(e2).any { it.contains("A quarter") })
        assertTrue(texts(e12).toString(), texts(e12).any { it.contains("Half of your 400 kcal daily average of active calories over 7 of the last 7 days") })
        assertTrue(texts(e11).toString(), texts(e11).any { it.contains("Half of your 600 kcal daily average of active calories over 4 of the last 7 days") })
        assertTrue(texts(e4).toString(), texts(e4).any { it.contains("Half of your 1,200 kcal daily average") })
        assertTrue(texts(e6).toString(), texts(e6).any { it.contains("A quarter of your") && it.contains("from active calories and steps") })
        val e12act = lines(e12).first { it.text.contains("Recent activity") }
        assertEquals(200, e12act.kcal)
        assertTrue(e12act.text, e12act.text.contains("+200"))
    }

    @Test fun `CG-14 cap line says 250 for lose and 500 for maintain and gain`() {
        assertTrue(texts(e10).toString(), texts(e10).any { it.contains("Capped at 500 kcal") })
        val loseCapped = e1.copy(activity = everyDay(active = 1200.0))
        assertTrue(texts(loseCapped).toString(), texts(loseCapped).any { it.contains("Capped at 250 kcal") })
        assertFalse(texts(loseCapped).any { it.contains("Capped at 500 kcal") })
        assertFalse(texts(e11).toString(), texts(e11).any { it.contains("Capped at") })
        assertFalse(texts(e12).any { it.contains("Capped at") })
    }

    @Test fun `CG-14 E4 activity line shows plus 500`() {
        val act = lines(e4).first { it.text.contains("Recent activity") }
        assertEquals(500, act.kcal)
        assertTrue(act.text, act.text.contains("+500"))
    }

    @Test fun `CG-14 E6 sub-line counts 4 of the last 7 days`() =
        assertTrue(texts(e6).toString(), texts(e6).any { it.contains("4 of the last 7 days") })

    @Test fun `CG-14 neutral wording, no earned or burn it off`() {
        for ((_, i) in all) {
            val t = texts(i).joinToString(" ").lowercase()
            for (bad in listOf("earned", "burn it off", "cheat", "reward")) assertFalse("$bad in $t", t.contains(bad))
        }
    }

    @Test fun `CG-14 stale weight line after 30 days`() {
        val old = ready(e1.copy(weight = hc(75.0, today.minusDays(31))))
        assertTrue(CalorieGoal.weightIsStale(old, zone))
        val oldTexts = CalorieGoal.breakdown(old, zone, locale).flatMap { listOf(it.text) + it.details }
        assertTrue(oldTexts.toString(), oldTexts.any { it.contains("Weighed more than a month ago. A newer weight gives a better estimate.") })
        val fresh = ready(e1.copy(weight = hc(75.0, today.minusDays(29))))
        assertFalse(CalorieGoal.weightIsStale(fresh, zone))
        assertFalse(CalorieGoal.breakdown(fresh, zone, locale).flatMap { listOf(it.text) + it.details }.any { it.contains("Weighed more than") })
    }

    @Test fun `CG-14 weight exactly 30 days old is not stale`() {
        val g = ready(e1.copy(weight = hc(75.0, today.minusDays(30))))
        assertFalse(CalorieGoal.weightIsStale(g, zone))
    }

    @Test fun `CG-14 profile weight also gets the stale line`() {
        val g = ready(e1.copy(weight = prof(75.0, today.minusDays(60))))
        assertTrue(CalorieGoal.weightIsStale(g, zone))
    }

    // ---- CG-15 estimate wording ----

    @Test fun `CG-15 estimate text matches the spec`() = assertEquals(
        "An estimate from a standard formula and your recent activity. It is not medical or dietary advice. If you are " +
            "pregnant or breastfeeding, have a medical condition, or are on a supervised diet, use a Fixed goal agreed with " +
            "your doctor or dietitian.",
        CalorieGoal.ESTIMATE_TEXT,
    )

    // ---- CG-13 / CG-16 texts ----

    @Test fun `CG-13 today text`() = assertEquals("Today: 1,940 kcal", CalorieGoal.todayText(ready(e1), locale))

    @Test fun `CG-13 summary card number, label, support line and short note`() {
        assertEquals("1,940 kcal", CalorieGoal.summaryNumber(ready(e1), locale))
        assertEquals("Today's goal", CalorieGoal.SUMMARY_LABEL)
        assertEquals("Worked out from your profile and recent activity", CalorieGoal.SUMMARY_SUPPORT)
        assertEquals("How it is worked out", CalorieGoal.HOW_LABEL)
        assertEquals("An estimate, not medical advice.", CalorieGoal.SHORT_NOTE)
    }

    @Test fun `CG-16 Auto button TalkBack label`() = assertEquals(
        "Automatic calorie goal, 1,940 kilocalories. Show how it is worked out",
        CalorieGoal.autoButtonLabel(ready(e1), locale),
    )

    // ---- CG-12 modes ----

    @Test fun `CG-12 new install with no target starts Automatic`() = assertEquals(CalorieGoal.AUTOMATIC, CalorieGoal.resolvedMode(null, null))
    @Test fun `CG-12 existing target with no stored mode starts Fixed`() = assertEquals(CalorieGoal.FIXED, CalorieGoal.resolvedMode(null, 2000))
    @Test fun `CG-12 stored mode is never switched`() {
        assertEquals(CalorieGoal.AUTOMATIC, CalorieGoal.resolvedMode("automatic", 2000))
        assertEquals(CalorieGoal.FIXED, CalorieGoal.resolvedMode("fixed", null))
    }
    @Test fun `CG-12 unknown stored mode falls back by the target`() {
        assertEquals(CalorieGoal.FIXED, CalorieGoal.resolvedMode("bogus", 2000))
        assertEquals(CalorieGoal.AUTOMATIC, CalorieGoal.resolvedMode("bogus", null))
    }
    @Test fun `CG-12 switching to Fixed fills last Fixed, else today's automatic, else empty`() {
        assertEquals(1800, CalorieGoal.fixedValueOnSwitch(1800, 1940))
        assertEquals(1940, CalorieGoal.fixedValueOnSwitch(null, 1940))
        assertNull(CalorieGoal.fixedValueOnSwitch(null, null))
        assertEquals(1800, CalorieGoal.fixedValueOnSwitch(1800, null))
    }

    // ---- CG-18 Claude line ----

    private val allKinds = HealthKind.entries.toSet()

    @Test fun `CG-18 Fixed keeps the plain line`() {
        val line = CalorieGoal.claudeLine(CalorieGoal.FIXED, 2000, ready(e1), emptySet())
        assertNotNull(line)
        assertTrue(line!!, line.startsWith("Daily calorie target: "))
        assertTrue(line, line.contains("2,000 kcal") || line.contains("2000 kcal"))
        assertFalse(line.contains("automatic"))
    }

    @Test fun `CG-18 Fixed with no target sends no line`() = assertNull(CalorieGoal.claudeLine(CalorieGoal.FIXED, null, ready(e1), allKinds))

    @Test fun `CG-18 Automatic with every used kind shared sends the automatic line`() =
        assertEquals("Daily calorie target: 1940 kcal (automatic estimate for today)", CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, 2000, ready(e1), allKinds))

    @Test fun `CG-18 weight from Health Connect with weight sharing off sends no line`() {
        val g = ready(e1)
        assertNull(CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, null, g, allKinds - HealthKind.WEIGHT))
    }

    @Test fun `CG-18 activity credit from active calories needs active calories shared`() {
        val g = ready(e1)
        assertEquals(setOf(HealthKind.WEIGHT, HealthKind.ACTIVE_CALORIES), g.usedHealthKinds)
        assertNull(CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, null, g, allKinds - HealthKind.ACTIVE_CALORIES))
        assertNotNull(CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, null, g, setOf(HealthKind.WEIGHT, HealthKind.ACTIVE_CALORIES)))
        // Steps and height were not used, so they need not be shared.
        assertNotNull(CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, null, g, allKinds - HealthKind.STEPS - HealthKind.HEIGHT))
    }

    @Test fun `CG-18 steps credit needs steps shared`() {
        val g = ready(e2) // weight from Health Connect, steps only
        assertEquals(setOf(HealthKind.WEIGHT, HealthKind.STEPS), g.usedHealthKinds)
        assertNull(CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, null, g, allKinds - HealthKind.STEPS))
    }

    @Test fun `CG-18 mixed credit needs both activity kinds`() {
        val g = ready(e6)
        assertTrue(HealthKind.ACTIVE_CALORIES in g.usedHealthKinds && HealthKind.STEPS in g.usedHealthKinds)
    }

    @Test fun `CG-18 profile weight and height with no credit need nothing shared`() {
        val g = ready(e7)
        assertEquals(emptySet<HealthKind>(), g.usedHealthKinds)
        assertEquals("Daily calorie target: 2040 kcal (automatic estimate for today)", CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, null, g, emptySet()))
    }

    @Test fun `CG-18 too few activity days means activity kinds were not used`() {
        val g = ready(e5)
        assertFalse(HealthKind.ACTIVE_CALORIES in g.usedHealthKinds)
        assertNotNull(CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, null, g, setOf(HealthKind.WEIGHT)))
    }

    @Test fun `CG-18 height from Health Connect needs height shared`() {
        val g = ready(e7.copy(height = hc(175.0)))
        assertEquals(setOf(HealthKind.HEIGHT), g.usedHealthKinds)
        assertNull(CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, null, g, emptySet()))
    }

    @Test fun `CG-18 Automatic with no goal for today sends no line`() = assertNull(CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, 2000, null, allKinds))

    @Test fun `CG-18 the automatic line carries no breakdown figures`() {
        val line = CalorieGoal.claudeLine(CalorieGoal.AUTOMATIC, null, ready(e1), allKinds)!!
        for (bad in listOf("75", "175", "2040", "2,040", "kg", "cm", "steps")) assertFalse("$bad in $line", line.contains(bad))
    }
}
