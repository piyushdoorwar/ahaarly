package com.piyushdoorwar.ahaarly.data.prefs

import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.goal.ProteinGoal
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProteinSettingsTest {
    @Test fun `PT-12 the two choices are independent`() {
        val today = DailyTargets(2000, 110, caloriesAutomatic = true, proteinAutomatic = true)
        val automaticBoth = AboutMe(calorieMode = "automatic", proteinMode = "automatic", calorieTarget = 1800, proteinTarget = 90)
        assertEquals(today, savedTargets(today, automaticBoth, null, null))
        assertEquals(DailyTargets(1800, 110, proteinAutomatic = true),
            savedTargets(today, automaticBoth.copy(calorieMode = "fixed"), null, null))
        assertEquals(DailyTargets(2000, 90, caloriesAutomatic = true),
            savedTargets(today, automaticBoth.copy(proteinMode = "fixed"), null, null))
        assertEquals(DailyTargets(1800, 90),
            savedTargets(today, automaticBoth.copy(calorieMode = "fixed", proteinMode = "fixed"), null, null))
    }

    @Test fun `PT-13 upgrade keeps a typed protein target Fixed and leaves calories to its own rule`() {
        val upgraded = AboutMe(proteinTarget = 90)
        assertEquals(false, upgraded.automaticProtein)
        assertEquals(true, upgraded.automaticCalories)
        assertEquals(true, AboutMe(calorieTarget = 2000).automaticProtein)
    }

    @Test fun `PT-21 restore keeps a known mode and answer only`() {
        val kept = restoredCalorieGoalFields(AboutMe(proteinMode = "automatic", strength = ProteinGoal.STRENGTH_ONE))
        assertEquals("automatic" to "one", kept.proteinMode to kept.strength)
        val dropped = restoredCalorieGoalFields(AboutMe(proteinMode = "other", strength = "daily"))
        assertNull(dropped.proteinMode)
        assertNull(dropped.strength)
    }

    @Test fun `PT-21 the profile sync carries only the last Fixed protein target`() {
        val about = AboutMe(proteinMode = "automatic", proteinTarget = 90, strength = "two_plus")
        val payload = AuthPolicy.toUpdatePayload("A", about, null, null, emptySet())
        assertEquals(90, payload.profile?.proteinTarget)
    }

    @Test fun `PT-19 the profile block carries no strength answer`() {
        val text = AboutMe(proteinMode = "automatic", strength = "two_plus").promptText(null, null)
        assertEquals("", text)
    }
}
