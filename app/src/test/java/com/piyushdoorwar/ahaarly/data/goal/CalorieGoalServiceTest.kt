package com.piyushdoorwar.ahaarly.data.goal

import android.app.Application
import com.piyushdoorwar.ahaarly.core.goal.CalorieGoal
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** CG-09c: today's goal from the earlier shares is worked out once more. Invented profile; no Health Connect here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class CalorieGoalServiceTest {
    @Test fun `CG-09c today's stored goal is reworked once, and stays when none can be worked out`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val settings = SettingsStore(context)
        var now = LocalDate.parse("2027-01-02").atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val today = LocalDate.parse("2027-01-02")
        val service = CalorieGoalService(settings, HealthConnectGateway(context)) { now }
        val about = AboutMe(birthYear = 1997, sex = "male", goal = "lose", weightKg = 75.0, weightSavedAt = now,
            heightCm = 175.0, heightSavedAt = now, calorieMode = CalorieGoal.AUTOMATIC, proteinMode = CalorieGoal.AUTOMATIC)
        settings.saveProfile("Invented", about, null, null)
        service.recomputeAfterEdit()
        val current = requireNotNull(settings.values.first().automaticGoalFor(today))
        // What the earlier build left behind: no shares mark and another number.
        val old = current.copy(calories = 1940, shares = 1)
        val yesterday = today.minusDays(1)
        now -= 86_400_000L
        settings.recordAutomaticGoal(yesterday, old.copy(date = yesterday.toString()))
        now += 86_400_000L
        settings.recordAutomaticGoal(today, old)

        // No weight to work with: the stored goal stays.
        settings.saveProfile("Invented", about.copy(weightKg = null, weightSavedAt = null), null, null)
        service.ensureToday()
        assertEquals(1940, settings.values.first().automaticGoalFor(today)?.calories)

        settings.saveProfile("Invented", about, null, null)
        now += CalorieGoalService.RETRY_MS
        service.ensureToday()
        val reworked = settings.values.first()
        assertEquals(current.calories, reworked.automaticGoalFor(today)?.calories)
        assertEquals(CalorieGoal.SHARES, reworked.automaticGoalFor(today)?.shares)
        assertEquals(1940, reworked.dashboard.targetsOn(yesterday).calories)
        service.ensureToday()
        assertEquals(reworked.automaticGoalFor(today), settings.values.first().automaticGoalFor(today))
    }
}
