package com.piyushdoorwar.ahaarly.core.goal

import com.piyushdoorwar.ahaarly.core.goal.ProteinGoal.STRENGTH_ONE as ONE
import com.piyushdoorwar.ahaarly.core.goal.ProteinGoal.STRENGTH_TWO_PLUS as TWO
import com.piyushdoorwar.ahaarly.core.goal.ProteinGoal.STRENGTH_NONE as NONE
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProteinGoalTest {
    private val today = LocalDate.of(2026, 12, 22)
    private val at = today.minusDays(4).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun days(count: Int = 7, active: Double? = null, steps: Long? = null) =
        CalorieGoal.activityDates(today).take(count).map { ActivityDay(it, active, steps) }

    private fun inputs(
        goal: String? = null, age: Int? = 30, kg: Double? = 75.0, cm: Double? = 175.0, activity: List<ActivityDay> = emptyList(),
        source: MeasureSource = MeasureSource.PROFILE,
    ) = GoalInputs(age?.let { today.year - it }, null, goal, kg?.let { MeasureChoice(it, source, at) },
        cm?.let { MeasureChoice(it, source, at) }, activity)

    private fun target(inputs: GoalInputs, strength: String? = null) =
        (ProteinGoal.compute(inputs, strength, today) as ProteinOutcome.Ready).target

    private fun check(grams: Int, upper: Int?, inputs: GoalInputs, strength: String? = null) {
        val target = target(inputs, strength)
        assertEquals(grams to upper, target.grams to target.upperGrams)
    }

    @Test fun `PT-08 worked examples P1 to P8`() {
        check(120, 165, inputs("gain"), TWO)
        check(65, null, inputs("maintain", age = 40, kg = 90.0, cm = 160.0), NONE)
        check(100, 155, inputs("lose", kg = 90.0, cm = 160.0), TWO)
        check(75, null, inputs("lose", kg = 90.0, cm = 160.0), NONE)
        check(105, null, inputs("lose", activity = days(active = 400.0)), NONE)
        check(90, null, inputs("lose", activity = days(2, active = 600.0)), NONE)
        check(90, null, inputs("maintain"), ONE)
        check(75, null, inputs("maintain", activity = days(active = 299.0)), NONE)
    }

    @Test fun `PT-08 worked examples P9 to P16`() {
        check(90, null, inputs("maintain", activity = days(active = 300.0)), NONE)
        check(90, null, inputs("maintain", activity = days(steps = 12_000)), NONE)
        check(75, null, inputs("maintain", activity = days(steps = 11_999)), NONE)
        check(65, null, inputs("maintain", age = 70, kg = 55.0, cm = 155.0), NONE)
        check(55, null, inputs("maintain", age = 64, kg = 55.0, cm = 155.0), NONE)
        check(90, 100, inputs("maintain", kg = 62.5, cm = 170.0), TWO)
        check(130, 190, inputs("lose", kg = 80.0, cm = 180.0), TWO)
        check(75, null, inputs())
    }

    @Test fun `PT-01 unanswered gives the same number as None`() {
        assertEquals(target(inputs("lose"), NONE).grams, target(inputs("lose"), null).grams)
    }

    @Test fun `PT-03 missing data and ages give no target`() {
        fun why(inputs: GoalInputs) = ProteinGoal.compute(inputs, null, today) as ProteinOutcome.Unavailable
        assertEquals(listOf(MissingInput.BIRTH_YEAR, MissingInput.WEIGHT, MissingInput.HEIGHT),
            why(inputs(age = null, kg = null, cm = null)).missing)
        assertEquals("Automatic targets are for adults 18 and over.", why(inputs(age = 17)).ageMessage)
        assertEquals("Check your birth year in Personal information.", why(inputs(age = 101)).ageMessage)
    }

    @Test fun `PT-15 breakdown for P1, P2, P12, P8 and P6`() {
        fun lines(inputs: GoalInputs, strength: String?) =
            ProteinGoal.breakdown(target(inputs, strength), ZoneOffset.UTC).flatMap { listOf(it.text) + it.details }
        val p1 = lines(inputs("gain"), TWO)
        assertTrue("1.6 g for each kg: strength training 2 or more days, gaining weight" in p1)
        assertTrue("Today's target 120 g (rounded to 5 g)" in p1)
        assertTrue(p1.any { it.startsWith("Range 120 to 165 g. The target is the low end") })
        val p2 = lines(inputs("maintain", age = 40, kg = 90.0, cm = 160.0), NONE)
        assertTrue("Weight used 64.0 kg" in p2)
        assertTrue("Your weight is 90.0 kg. For 160 cm, protein is worked out on 64.0 kg." in p2)
        assertTrue("At least 1.2 g for each kg from age 65" in lines(inputs("maintain", age = 70, kg = 55.0, cm = 155.0), NONE))
        assertTrue("Recent activity: 299 kcal a day on average. 300 or more counts as active." in
            lines(inputs("maintain", activity = days(active = 299.0)), NONE))
        assertTrue("Not enough activity data in the last 7 days (2 of 7 days), so counted as not active." in
            lines(inputs("lose", activity = days(2, active = 600.0)), NONE))
        assertTrue("1.0 g for each kg: mostly sitting, goal not set, so maintaining" in lines(inputs(), null))
    }

    @Test fun `PT-19 the Claude line needs every used kind shared and carries no range or answer`() {
        val target = target(inputs("maintain", activity = days(active = 100.0), source = MeasureSource.HEALTH_CONNECT), NONE)
        val used = setOf(HealthKind.WEIGHT, HealthKind.HEIGHT, HealthKind.ACTIVE_CALORIES)
        assertEquals(used, target.usedHealthKinds)
        assertEquals("Daily protein target: 75 g (automatic estimate for today)",
            ProteinGoal.claudeLine(CalorieGoal.AUTOMATIC, 90, target, used))
        assertNull(ProteinGoal.claudeLine(CalorieGoal.AUTOMATIC, 90, target, used - HealthKind.WEIGHT))
        assertEquals("Daily protein target: 90 g", ProteinGoal.claudeLine(CalorieGoal.FIXED, 90, target, emptySet()))
    }

    @Test fun `PT-13 a set target is Fixed, none is Automatic`() {
        assertEquals(CalorieGoal.FIXED, CalorieGoal.sharedMode(null, null, null, 90))
        assertEquals(CalorieGoal.AUTOMATIC, CalorieGoal.sharedMode(null, null, null, null))
    }
}
