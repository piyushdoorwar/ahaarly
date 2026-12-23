package com.piyushdoorwar.ahaarly.data.prefs

import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.goal.ProteinGoal
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProteinSettingsTest {
    @Test fun `PT-12 one choice covers calories and protein`() {
        val today = DailyTargets(2000, 110, caloriesAutomatic = true, proteinAutomatic = true)
        val automatic = AboutMe(calorieMode = "automatic", proteinMode = "automatic", calorieTarget = 1800, proteinTarget = 90)
        assertEquals(today, savedTargets(today, automatic, null, null))
        assertEquals(DailyTargets(1800, 90),
            savedTargets(today, automatic.copy(calorieMode = "fixed", proteinMode = "fixed"), null, null))
    }

    @Test fun `PT-13 an unchosen profile with a typed number is Fixed for both`() {
        for (about in listOf(AboutMe(proteinTarget = 90), AboutMe(calorieTarget = 2000))) {
            assertEquals(false, about.automaticProtein)
            assertEquals(false, about.automaticCalories)
        }
        assertEquals(true, AboutMe().automaticProtein)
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
