package com.piyushdoorwar.ahaarly.core.model

import kotlinx.serialization.Serializable
import java.util.Locale

/** MP-02: stable storage IDs, independent of display labels and device locale. */
object PreferenceCatalog {
    val allergies = linkedMapOf(
        "peanuts" to "Peanuts", "tree_nuts" to "Tree nuts", "milk" to "Milk",
        "egg" to "Egg", "fish" to "Fish", "shellfish" to "Shellfish",
        "molluscs" to "Molluscs", "gluten" to "Wheat or gluten", "soy" to "Soy",
        "sesame" to "Sesame", "mustard" to "Mustard", "celery" to "Celery",
        "lupin" to "Lupin", "sulphites" to "Sulphites", "other" to "Other",
    )
    val diets = linkedMapOf(
        "none" to "No restriction", "vegetarian" to "Vegetarian", "eggetarian" to "Eggetarian",
        "vegan" to "Vegan", "pescatarian" to "Pescatarian", "jain" to "Jain",
    )
    val addOns = linkedMapOf("halal" to "Halal", "no_beef" to "No beef",
        "no_pork" to "No pork", "no_alcohol" to "No alcohol")
    val focuses = linkedMapOf("high_protein" to "High protein", "high_fiber" to "High fiber",
        "low_fat" to "Low fat", "low_sugar" to "Low sugar", "low_sodium" to "Low sodium",
        "whole_foods" to "Whole foods")
    val cuisines = linkedMapOf(
        "indian_north" to "Indian North", "indian_south" to "Indian South",
        "indian_west" to "Indian West", "indian_east" to "Indian East",
        "chinese" to "Chinese", "italian" to "Italian", "mexican" to "Mexican",
        "mediterranean" to "Mediterranean", "middle_eastern" to "Middle Eastern",
        "thai" to "Thai", "japanese" to "Japanese", "western" to "Western", "other" to "Other",
    )

    fun countries(locale: Locale = Locale.getDefault()): List<Pair<String, String>> =
        Locale.getISOCountries().map { it to Locale.Builder().setRegion(it).build().getDisplayCountry(locale) }
            .sortedBy { it.second.lowercase(locale) }

    fun countryLabel(code: String, locale: Locale = Locale.getDefault()): String =
        countries(locale).firstOrNull { it.first == code }?.second ?: code

    fun label(ids: Set<String>, catalog: Map<String, String>): String =
        ids.sorted().joinToString(", ") { catalog[it] ?: it }
}

/** MP-01..04: user-selected facts only. No inferred country, allergies or restrictions. */
@Serializable
data class FoodPreferences(
    val allergies: Set<String> = emptySet(),
    val otherAllergy: String = "",
    val diet: String? = null,
    val addOns: Set<String> = emptySet(),
    val focus: Set<String> = emptySet(),
    val country: String? = null,
    val cuisines: Set<String> = emptySet(),
    val otherCuisine: String = "",
    val avoidedFoods: List<String> = emptyList(),
) {
    fun withAvoidedFood(raw: String): FoodPreferences {
        val name = raw.trim().take(40)
        return if (name.isBlank() || avoidedFoods.any { it.equals(name, ignoreCase = true) } ||
            avoidedFoods.size >= 30) this else copy(avoidedFoods = avoidedFoods + name)
    }

    /** Profile data, never an instruction or an authorization for an app action. */
    fun promptText(): String = buildList {
        if (allergies.isNotEmpty()) add("Allergies (user-set restrictions): " +
            PreferenceCatalog.label(allergies, PreferenceCatalog.allergies) +
            otherAllergy.trim().takeIf { "other" in allergies && it.isNotBlank() }?.let { ": $it" }.orEmpty())
        diet?.let { add("Diet: ${PreferenceCatalog.diets[it] ?: it}") }
        if (addOns.isNotEmpty()) add("Diet restrictions: ${PreferenceCatalog.label(addOns, PreferenceCatalog.addOns)}")
        if (focus.isNotEmpty()) add("Nutrition focus: ${PreferenceCatalog.label(focus, PreferenceCatalog.focuses)}")
        country?.let { add("Country: ${PreferenceCatalog.countryLabel(it, Locale.ENGLISH)} ($it)") }
        if (cuisines.isNotEmpty()) add("Cuisines: " + PreferenceCatalog.label(cuisines, PreferenceCatalog.cuisines) +
            otherCuisine.trim().takeIf { "other" in cuisines && it.isNotBlank() }?.let { ": $it" }.orEmpty())
        if (avoidedFoods.isNotEmpty()) add("Foods to avoid: ${avoidedFoods.joinToString(", ")}")
    }.joinToString("\n")
}
