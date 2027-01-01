package com.piyushdoorwar.ahaarly.core.goal

import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tester's black-box checks for CG-07 and CG-14 (spec 41). Invented profile. */
class ActivityCreditAcceptanceTest {
    private val day = LocalDate.parse("2027-01-02")
    private fun days(vararg v: ActivityDay?) = (1..7).map { i -> (v.getOrNull(i - 1) ?: ActivityDay(day)).copy(date = day.minusDays(i.toLong())) }
    private fun active(vararg kcal: Double) = days(*kcal.map { ActivityDay(day, activeKcal = it) }.toTypedArray())
    private fun seven(kcal: Double) = active(*DoubleArray(7) { kcal })
    private fun credit(goal: String?, d: List<ActivityDay>) = CalorieGoal.activity(d, day, 75.0, goal).second
    private fun inputs(goal: String?, d: List<ActivityDay>) = GoalInputs(1997, "male", goal,
        MeasureChoice(75.0, MeasureSource.PROFILE, 0), MeasureChoice(175.0, MeasureSource.PROFILE, 0), d)
    private fun goal(g: String?, d: List<ActivityDay>) = (CalorieGoal.compute(inputs(g, d), day) as GoalOutcome.Ready).goal
    private fun lines(g: String?, d: List<ActivityDay>) = CalorieGoal.breakdown(goal(g, d), ZoneId.of("Asia/Kolkata"), Locale.US)
    private fun activityLine(g: String?, d: List<ActivityDay>) = lines(g, d).single { it.text.startsWith("Recent activity") || it.text.startsWith("Not enough") }

    @Test fun `CG-07 shares and caps at the cap points`() {
        mapOf(989.0 to 490, 990.0 to 500, 1020.0 to 500).forEach { (a, c) -> assertEquals("lose $a", c, credit("lose", seven(a))) }
        for (g in listOf("maintain", null))
            mapOf(994.0 to 990, 995.0 to 1000, 1020.0 to 1000).forEach { (a, c) -> assertEquals("$g $a", c, credit(g, seven(a))) }
        mapOf(950.0 to 1050, 995.0 to 1090, 996.0 to 1100, 1020.0 to 1100).forEach { (a, c) -> assertEquals("gain $a", c, credit("gain", seven(a))) }
    }

    @Test fun `CG-07 exact decimals and halves up`() {
        assertEquals(10, credit("lose", seven(10.0)))
        assertEquals(0, credit("lose", seven(9.98)))
        assertEquals(60, credit("gain", seven(50.0)))
        assertEquals(170, credit("gain", seven(150.0)))
        // Means that do not end: 2986/3 -> 1094.87, 2987/3 -> 1095.23.
        assertEquals(1090, credit("gain", active(995.0, 995.0, 996.0)))
        assertEquals(1100, credit("gain", active(995.0, 996.0, 996.0)))
    }

    @Test fun `CG-07 under three days of data gives nothing, extremes are capped`() {
        assertEquals(0, credit("gain", active(5000.0, 5000.0)))
        assertEquals(0, credit("maintain", active(5000.0, 5000.0, 0.0, 0.0)))
        assertEquals(0, credit("lose", days()))
        assertEquals(500, credit("lose", seven(1_000_000.0)))
        assertEquals(1000, credit(null, seven(1_000_000.0)))
        assertEquals(1100, credit("gain", seven(1_000_000.0)))
    }

    @Test fun `CG-07 E1 E4 E10 E11 E12 goals and saving another goal`() {
        assertEquals(2040, goal("lose", seven(400.0)).calories)
        assertEquals(2440, goal("maintain", seven(400.0)).calories)
        assertEquals(2440, goal(null, seven(400.0)).calories)
        assertEquals(2680, goal("gain", seven(400.0)).calories)
        assertEquals(3040, goal("maintain", seven(1200.0)).calories)
    }

    @Test fun `CG-14 sub-line names the share`() {
        assertEquals("Half of your 400 kcal daily average of active calories over 7 of the last 7 days", activityLine("lose", seven(400.0)).details.first())
        assertEquals("All of your 400 kcal daily average of active calories over 7 of the last 7 days", activityLine("maintain", seven(400.0)).details.first())
        assertEquals("All of your 400 kcal daily average of active calories over 7 of the last 7 days", activityLine(null, seven(400.0)).details.first())
        val gain = activityLine("gain", active(700.0, 500.0, 650.0, 550.0))
        assertEquals("110% of your 600 kcal daily average of active calories over 4 of the last 7 days", gain.details.first())
        assertEquals(660, gain.kcal)
        assertTrue(CalorieGoal.spoken(gain.details.first()), CalorieGoal.spoken(gain.details.first()).startsWith("110 percent"))
    }

    @Test fun `CG-14 cap line only when the rounded share is over the cap`() {
        fun cap(g: String?, a: Double) = activityLine(g, seven(a)).details.filter { it.startsWith("Capped") }
        assertEquals(emptyList<String>(), cap("lose", 1000.0))
        assertEquals(emptyList<String>(), cap("lose", 1009.0))
        assertEquals(listOf("Capped at 500 kcal"), cap("lose", 1010.0))
        assertEquals(emptyList<String>(), cap("maintain", 1000.0))
        assertEquals(listOf("Capped at 1,000 kcal"), cap("maintain", 1200.0))
        assertEquals(listOf("Capped at 1,000 kcal"), cap(null, 1200.0))
        assertEquals(emptyList<String>(), cap("gain", 996.0))
        assertEquals(listOf("Capped at 1,100 kcal"), cap("gain", 1200.0))
    }

    @Test fun `CG-14 steps and mixed days keep their wording, lines add up`() {
        val steps = days(*Array(7) { ActivityDay(day, steps = 8000) })
        assertTrue(activityLine("maintain", steps).details.first(), "of steps, as calories" in activityLine("maintain", steps).details.first())
        val mixed = days(ActivityDay(day, activeKcal = 300.0), ActivityDay(day, steps = 8000), ActivityDay(day, steps = 8000))
        assertTrue(activityLine("gain", mixed).details.first(), "from active calories and steps" in activityLine("gain", mixed).details.first())
        assertEquals("Not enough activity data in the last 7 days (2 of 7 days)", activityLine("gain", active(1.0, 1.0)).let { (it.details + it.text).first { s -> s.startsWith("Not enough") } })
        for (g in listOf("lose", "maintain", "gain", null)) for (d in listOf(seven(1200.0), steps, mixed, days()))
            assertEquals(goal(g, d).calories, lines(g, d).sumOf { it.kcal ?: 0 })
    }
}
