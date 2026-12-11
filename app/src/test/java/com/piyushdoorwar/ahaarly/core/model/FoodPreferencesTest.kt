package com.piyushdoorwar.ahaarly.core.model

import com.piyushdoorwar.ahaarly.core.auth.AuthCodec
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class FoodPreferencesTest {
    @Test fun MP_02_stable_unknown_ids_round_trip() {
        val preferences = FoodPreferences(allergies = setOf("peanuts", "future_allergen"),
            diet = "future_diet", country = "IN", cuisines = setOf("indian_north", "future_cuisine"))
        val about = AboutMe(notes = "Legacy notes", foodPreferences = preferences)
        assertEquals(about, Json.decodeFromString<AboutMe>(Json.encodeToString(about)))
        assertTrue(about.promptText().contains("future_allergen"))
        assertTrue(about.promptText().contains("India"))
    }

    @Test fun MP_03_legacy_notes_survive_without_inferred_preferences() {
        val old = Json.decodeFromString<AboutMe>("""{"notes":"Vegetarian, no peanuts"}""")
        assertEquals("Vegetarian, no peanuts", old.notes)
        assertEquals(FoodPreferences(), old.foodPreferences)
    }

    @Test fun MP_01_avoided_foods_deduplicate_without_changing_allergies() {
        val original = FoodPreferences(allergies = setOf("milk"))
        val updated = original.withAvoidedFood("  Okra  ").withAvoidedFood("okra")
        assertEquals(listOf("Okra"), updated.avoidedFoods)
        assertEquals(original.allergies, updated.allergies)
        assertEquals(updated, updated.withAvoidedFood(" "))
    }

    @Test fun MP_04_prompt_distinguishes_allergies_from_dislikes() {
        val value = FoodPreferences(allergies = setOf("peanuts"), focus = setOf("high_protein"),
            avoidedFoods = listOf("Okra"), otherAllergy = "Not selected")
        assertTrue(value.promptText().contains("Allergies (user-set restrictions): Peanuts"))
        assertTrue(value.promptText().contains("Foods to avoid: Okra"))
        assertFalse(value.promptText().contains("Not selected"))
        assertTrue(value.promptText().contains("Nutrition focus: High protein"))
    }
}
