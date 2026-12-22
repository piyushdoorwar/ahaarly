package com.piyushdoorwar.ahaarly.core.model

import com.piyushdoorwar.ahaarly.core.goal.CalorieGoal
import com.piyushdoorwar.ahaarly.core.goal.ProteinGoal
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
    /** CG-11, CG-12: "automatic" or "fixed"; null until the user saves Daily targets, then resolved by [mode]. */
    val calorieMode: String? = null,
    /** CG-16a: optional Profile weight and height for the automatic goal, with when each was saved. Local only (CG-18, CG-20). */
    val weightKg: Double? = null,
    val weightSavedAt: Long? = null,
    val heightCm: Double? = null,
    val heightSavedAt: Long? = null,
    /** PT-12, PT-13: "automatic" or "fixed" for protein, independent of calories; null is resolved by [proteinModeInEffect]. */
    val proteinMode: String? = null,
    /** PT-01: the strength training answer; null is unanswered. Never sent anywhere. */
    val strength: String? = null,
) {
    /** CG-12: the calorie goal mode in effect. [calorieTarget] is always the last Fixed number. */
    val mode: String get() = CalorieGoal.resolvedMode(calorieMode, calorieTarget)
    val automaticCalories: Boolean get() = mode == CalorieGoal.AUTOMATIC
    /** PT-13: [proteinTarget] is always the last Fixed number. */
    val proteinModeInEffect: String get() = ProteinGoal.resolvedMode(proteinMode, proteinTarget)
    val automaticProtein: Boolean get() = proteinModeInEffect == CalorieGoal.AUTOMATIC
    /** Either number is worked out on the phone, so the Health Connect reads are needed (CG-17, PT-22). */
    val automaticTargets: Boolean get() = automaticCalories || automaticProtein

    /**
     * The short block sent in the cached system prompt; empty when nothing is set. [calorieLine] is the
     * CG-18 line ([CalorieGoal.claudeLine]) and [proteinLine] the PT-19 one ([ProteinGoal.claudeLine]); the Profile
     * weight, height and strength answer are never sent.
     */
    fun promptText(
        calorieLine: String? = calorieTarget?.let { "Daily calorie target: $it kcal" },
        proteinLine: String? = proteinTarget?.let { "Daily protein target: $it g" },
    ): String = listOfNotNull(
        birthYear?.let { "Born $it" },
        sex?.let { "Sex: $it" },
        goal?.let { "Goal: ${GOALS[it] ?: it}" },
        calorieLine,
        proteinLine,
        notes.trim().takeIf(String::isNotEmpty)?.let { "Notes: $it" },
        foodPreferences.promptText().takeIf(String::isNotEmpty),
    ).joinToString("\n")

    companion object {
        val SEXES = listOf("female", "male")
        val GOALS = linkedMapOf("lose" to "lose weight", "maintain" to "maintain weight", "gain" to "gain weight")
    }
}
