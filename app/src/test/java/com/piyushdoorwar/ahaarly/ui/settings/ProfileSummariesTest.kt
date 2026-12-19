package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileSummariesTest {
    private fun sums(year: String = "", sex: String? = null, goal: String? = null, calories: String = "", protein: String = "",
        fluids: String = "", steps: String = "", food: FoodPreferences = FoodPreferences()) =
        profileSummaries(year, sex, goal, calories, protein, fluids, steps, food)

    @Test fun PR_16_empty_draft_reads_not_set() {
        val value = sums()
        assertEquals("Not set", value.personal)
        assertEquals("Not set", value.targets)
        assertEquals("Not set", value.food)
    }

    @Test fun PR_16_summaries_use_the_unsaved_draft_and_leave_out_unset_targets() {
        val value = sums(year = "1990", sex = "female", goal = "lose", calories = "2000", protein = "90", fluids = "2000", steps = "8000")
        assertEquals("Born 1990 · Lose weight · Female", value.personal)
        assertEquals("2,000 kcal · 90 g protein · 2,000 mL · 8,000 steps", value.targets)
        assertEquals("1,800 kcal", sums(calories = "1800", protein = "x", fluids = "0").targets)
    }

    @Test fun PR_16_food_summary_names_the_diet_and_counts_allergies() {
        assertEquals("Vegetarian · 1 allergy", sums(food = FoodPreferences(diet = "vegetarian", allergies = setOf("peanuts"))).food)
        assertEquals("2 allergies", sums(food = FoodPreferences(allergies = setOf("peanuts", "milk"))).food)
    }

    @Test fun PR_19_a_page_is_found_by_its_key() {
        assertEquals(ProfileSection.TARGETS, ProfileSection.fromKey("targets"))
        assertNull(ProfileSection.fromKey("unknown"))
        assertNull(ProfileSection.fromKey(null))
    }
}
