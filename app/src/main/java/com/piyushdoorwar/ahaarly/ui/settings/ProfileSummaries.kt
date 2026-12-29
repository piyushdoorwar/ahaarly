package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import com.piyushdoorwar.ahaarly.core.model.PreferenceCatalog
import java.util.Locale

/** PR-16: the Profile pages, opened from the overview or from the Dashboard (PR-19). */
internal enum class ProfileSection(val key: String, val title: String) {
    PERSONAL("personal", "Personal information"),
    TARGETS("targets", "Daily targets"),
    FOOD("food", "Food preferences");

    companion object { fun fromKey(key: String?): ProfileSection? = entries.firstOrNull { it.key == key } }
}

/** PR-16: one-line summaries for the overview rows, from the shared unsaved draft. */
internal data class ProfileSummaries(val personal: String, val targets: String, val food: String)

internal fun profileSummaries(
    birthYear: String, sex: String?, goal: String?, calories: String, protein: String, fluids: String, steps: String,
    food: FoodPreferences,
    /** PR-17, CG-11: with Automatic on, calories read as today's goal "(auto)", and are left out until it is worked out. */
    automatic: Boolean = false, automaticKcal: Int? = null,
    /** PT-12: the same for protein, with its own choice. */
    automaticProtein: Boolean = false, automaticGrams: Int? = null,
): ProfileSummaries {
    fun number(text: String) = com.piyushdoorwar.ahaarly.core.format.NumberText.whole(text)?.takeIf { it > 0 }?.let { String.format(Locale.US, "%,d", it) }
    val allergyCount = food.allergies.size
    return ProfileSummaries(
        personal = listOfNotNull(
            birthYear.trim().takeIf { it.isNotEmpty() }?.let { "Born $it" },
            goal?.let { AboutMe.GOALS[it] ?: it }?.replaceFirstChar(Char::uppercase),
            sex?.replaceFirstChar(Char::uppercase),
        ).joinToString(" · ").ifEmpty { "Not set" },
        targets = listOfNotNull(
            if (automatic) automaticKcal?.let { number(it.toString())?.let { kcal -> "$kcal kcal (auto)" } }
            else number(calories)?.let { "$it kcal" },
            if (automaticProtein) automaticGrams?.let { number(it.toString())?.let { grams -> "$grams g protein (auto)" } }
            else number(protein)?.let { "$it g protein" },
            number(fluids)?.let { "$it mL" }, number(steps)?.let { "$it steps" },
        ).joinToString(" · ").ifEmpty { "Not set" },
        food = listOfNotNull(
            food.diet?.let { PreferenceCatalog.diets[it] ?: it },
            allergyCount.takeIf { it > 0 }?.let { "$it ${if (it == 1) "allergy" else "allergies"}" },
        ).joinToString(" · ").ifEmpty { "Not set" },
    )
}
