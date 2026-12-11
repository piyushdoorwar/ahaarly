package com.piyushdoorwar.ahaarly.data.backup

import com.piyushdoorwar.ahaarly.data.db.UsageRow
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.Json
import java.util.UUID

class SyncSettingsTrackerTest {
    private val initial = Settings(emptyList(), null, 30)

    @Test fun DS_01_backed_up_preferences_and_profile_are_projected() {
        val before = backedUpSettings(initial).associateBy { it.id }
        val after = backedUpSettings(initial.copy(profileName = "Fixture", photoDays = 7)).associateBy { it.id }
        assertEquals(setOf("profile", "preferences"), before.keys)
        assertNotEquals(before["profile"], after["profile"])
        assertNotEquals(before["preferences"], after["preferences"])
    }

    @Test fun MP_03_food_preferences_are_in_the_incremental_profile_projection() {
        val preferences = com.piyushdoorwar.ahaarly.core.model.FoodPreferences(allergies = setOf("peanuts"), country = "IN")
        val after = backedUpSettings(initial.copy(aboutMe = initial.aboutMe.copy(foodPreferences = preferences)))
        val profile = Json.decodeFromString<SyncProfile>(after.single { it.id == "profile" }.data)
        assertEquals(preferences, profile.profile.about_me.foodPreferences)
    }

    @Test fun MP_42_suggestion_toggle_is_backed_up_but_daily_dismissal_is_local() {
        val before = backedUpSettings(initial)
        val after = backedUpSettings(initial.copy(mealPlanSuggestion = false))
        assertNotEquals(before, after)
        assertEquals(false, Json.decodeFromString<BackupPreferences>(after.single { it.id == "preferences" }.data).mealPlanSuggestion)
        assertEquals(before, backedUpSettings(initial.copy(mealPlanDismissedDay = "2026-12-11")))
        assertTrue(Json.decodeFromString<BackupPreferences>("{}").mealPlanSuggestion)
    }

    @Test fun DS_04_device_only_settings_do_not_change_the_projection() {
        assertEquals(backedUpSettings(initial), backedUpSettings(initial.copy(
            hydrationSync = true, diagnosticsEnabled = false, accountCheckedAt = 100L,
            profileSyncVersion = "fixture", savePackagedFoods = false,
            catalogSharingNoticeSeen = true, dismissedBarcodeNudges = setOf("fixture"),
        )))
    }

    @Test fun DS_02_usage_identity_survives_serialization_and_local_id_changes() {
        val row = UsageRow(created_at = 1L, purpose = "chat", date = null, model = "fixture",
            input_tokens = 1, output_tokens = 2, cache_creation_tokens = 0, cache_read_tokens = 0,
            stop_reason = null, request_id = null)
        assertTrue(UUID.fromString(row.uid).version() == 4)
        assertEquals(row.uid, row.copy(id = 45).uid)
        assertEquals(row, Json.decodeFromString<UsageRow>(Json.encodeToString(row)))
        assertNotEquals(row.uid, UsageRow(created_at = 1L, purpose = "chat", date = null, model = "fixture",
            input_tokens = 1, output_tokens = 2, cache_creation_tokens = 0, cache_read_tokens = 0,
            stop_reason = null, request_id = null).uid)
    }
}
