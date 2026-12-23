package com.piyushdoorwar.ahaarly.data.prefs

import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardPreferences
import com.piyushdoorwar.ahaarly.core.goal.CalorieGoal
import com.piyushdoorwar.ahaarly.core.goal.GoalInputs
import com.piyushdoorwar.ahaarly.core.goal.GoalOutcome
import com.piyushdoorwar.ahaarly.core.goal.MeasureChoice
import com.piyushdoorwar.ahaarly.core.goal.MeasureSource
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.data.goal.GoalReadings
import com.piyushdoorwar.ahaarly.data.goal.goalInputs
import com.piyushdoorwar.ahaarly.core.goal.Reading
import java.time.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalorieGoalSettingsTest {
    private val today = LocalDate.parse("2026-12-21")
    private val goal = (CalorieGoal.compute(GoalInputs(1996, "male", "lose",
        MeasureChoice(75.0, MeasureSource.HEALTH_CONNECT, 1L), MeasureChoice(175.0, MeasureSource.PROFILE, 1L)), today)
        as GoalOutcome.Ready).goal

    @Test fun `CG-16a a Profile weight is dated when saved and keeps its date when unchanged`() {
        val first = withSavedDates(AboutMe(), AboutMe(weightKg = 75.0, heightCm = 175.0), 100L)
        assertEquals(100L, first.weightSavedAt)
        assertEquals(100L, first.heightSavedAt)
        val same = withSavedDates(first, first.copy(goal = "lose"), 200L)
        assertEquals(100L, same.weightSavedAt)
        val changed = withSavedDates(first, first.copy(weightKg = 80.0), 300L)
        assertEquals(300L, changed.weightSavedAt)
        assertEquals(100L, changed.heightSavedAt)
        val cleared = withSavedDates(first, first.copy(weightKg = null), 400L)
        assertNull(cleared.weightSavedAt)
    }

    @Test fun `CG-21 restore keeps a known mode and in-range weight and height, an old backup resolves by CG-12`() {
        val restored = restoredCalorieGoalFields(AboutMe(calorieMode = "automatic", weightKg = 75.0, weightSavedAt = 5,
            heightCm = 500.0, heightSavedAt = 6))
        assertEquals("automatic", restored.calorieMode)
        assertEquals(75.0, restored.weightKg!!, 0.0)
        assertEquals(5L, restored.weightSavedAt)
        assertNull(restored.heightCm)
        assertNull(restored.heightSavedAt)
        assertNull(restoredCalorieGoalFields(AboutMe(calorieMode = "sometimes")).calorieMode)
        assertEquals(CalorieGoal.FIXED, restoredCalorieGoalFields(AboutMe(calorieTarget = 2000)).mode)
        assertEquals(CalorieGoal.AUTOMATIC, restoredCalorieGoalFields(AboutMe()).mode)
    }

    @Test fun `CG-21 About me and the per-date marker round-trip through JSON and an old backup decodes`() {
        val about = AboutMe(calorieMode = "automatic", weightKg = 75.0, weightSavedAt = 5, heightCm = 175.5, heightSavedAt = 6)
        assertEquals(about, Json.decodeFromString<AboutMe>(Json.encodeToString(about)))
        val prefs = DashboardPreferences(mapOf("2026-12-21" to DailyTargets(calories = 1940, caloriesAutomatic = true)))
        assertEquals(prefs, Json.decodeFromString<DashboardPreferences>(Json.encodeToString(prefs)))
        val old = Json.decodeFromString<DashboardPreferences>("""{"targets":{"2026-12-20":{"calories":2000}}}""")
        assertFalse(old.targetsOn(today).caloriesAutomatic)
        assertNull(Json.decodeFromString<AboutMe>("""{"calorieTarget":2000}""").calorieMode)
    }

    @Test fun `CG-19 the calorie target in effect follows the mode`() {
        val automatic = Settings(photoDays = 30, aboutMe = AboutMe(calorieTarget = 2100, calorieMode = "automatic", proteinMode = "automatic"),
            automaticGoal = goal)
        assertEquals(1840, automatic.calorieTargetOn(today))
        assertNull(automatic.automaticGoalFor(today.plusDays(1)))
        val carried = automatic.copy(automaticGoal = null, dashboard = DashboardPreferences(
            mapOf("2026-12-20" to DailyTargets(calories = 1900, caloriesAutomatic = true))))
        assertEquals(1900, carried.calorieTargetOn(today))
        val fixed = automatic.copy(aboutMe = automatic.aboutMe.copy(calorieMode = "fixed", proteinMode = "fixed"))
        assertEquals(2100, fixed.calorieTargetOn(today))
        assertNull(fixed.automaticGoalFor(today))
    }

    @Test fun `CG-18 with weight from Health Connect and weight sharing off no calorie target line is sent`() {
        val settings = Settings(photoDays = 30, aboutMe = AboutMe(calorieMode = "automatic"), automaticGoal = goal,
            sharedKinds = emptySet())
        assertNull(settings.claudeCalorieLine(today))
        assertFalse(settings.aboutMe.promptText(settings.claudeCalorieLine(today)).contains("calorie"))
        val shared = settings.copy(sharedKinds = setOf(HealthKind.WEIGHT))
        assertEquals("Daily calorie target: 1840 kcal (automatic estimate for today)", shared.claudeCalorieLine(today))
        val fixed = Settings(photoDays = 30, aboutMe = AboutMe(calorieTarget = 2000, calorieMode = "fixed"))
        assertEquals("Daily calorie target: 2000 kcal", fixed.claudeCalorieLine(today))
    }

    @Test fun `CG-18 the Profile weight and height are never in the prompt`() {
        val about = AboutMe(birthYear = 1996, sex = "male", weightKg = 75.4, heightCm = 175.5, calorieMode = "automatic")
        val text = about.promptText(null)
        assertFalse(text.contains("75.4"))
        assertFalse(text.contains("175.5"))
        assertTrue(text.contains("Born 1996"))
    }

    @Test fun `CG-17 refusing all four reads still gives a goal from Profile values`() {
        val about = AboutMe(birthYear = 1996, sex = "male", goal = "lose", weightKg = 75.0, weightSavedAt = 1, heightCm = 175.0)
        val outcome = CalorieGoal.compute(goalInputs(about, GoalReadings(today, granted = emptySet())), today)
        assertEquals(1840, (outcome as GoalOutcome.Ready).goal.calories)
        assertTrue(outcome.goal.usedHealthKinds.isEmpty())
    }

    @Test fun `CG-02 a newer Health Connect weight beats an older Profile weight in the inputs`() {
        val about = AboutMe(weightKg = 75.0, weightSavedAt = 10)
        val inputs = goalInputs(about, GoalReadings(today, weights = listOf(Reading(72.0, 20))))
        assertEquals(72.0, inputs.weight!!.value, 0.0)
        assertEquals(75.0, goalInputs(about, null).weight!!.value, 0.0)
    }
}
