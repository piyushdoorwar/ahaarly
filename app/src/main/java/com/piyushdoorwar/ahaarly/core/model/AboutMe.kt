package com.piyushdoorwar.ahaarly.core.model

import kotlinx.serialization.Serializable

/** HX-05: optional facts and goals I share with Claude; stored on the device only. */
@Serializable
data class AboutMe(
    val birthYear: Int? = null,
    val sex: String? = null,
    val goal: String? = null,
    val calorieTarget: Int? = null,
    val proteinTarget: Int? = null,
    val notes: String = "",
    val foodPreferences: FoodPreferences = FoodPreferences(),
) {
    /** The short block sent in the cached system prompt; empty when nothing is set. */
    fun promptText(): String = listOfNotNull(
        birthYear?.let { "Born $it" },
        sex?.let { "Sex: $it" },
        goal?.let { "Goal: ${GOALS[it] ?: it}" },
        calorieTarget?.let { "Daily calorie target: $it kcal" },
        proteinTarget?.let { "Daily protein target: $it g" },
        notes.trim().takeIf(String::isNotEmpty)?.let { "Notes: $it" },
        foodPreferences.promptText().takeIf(String::isNotEmpty),
    ).joinToString("\n")

    companion object {
        val SEXES = listOf("female", "male")
        val GOALS = linkedMapOf("lose" to "lose weight", "maintain" to "maintain weight", "gain" to "gain weight")
    }
}
