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
    /** MP-61: the meals I plan, which become the Meal plan tab's slot tabs. */
    val mealSlots = linkedMapOf("breakfast" to "Breakfast", "lunch" to "Lunch", "snack" to "Snack", "dinner" to "Dinner")
    val cuisines = linkedMapOf(
        "indian_north" to "Indian North", "indian_south" to "Indian South",
        "indian_west" to "Indian West", "indian_east" to "Indian East",
        "chinese" to "Chinese", "italian" to "Italian", "mexican" to "Mexican",
        "mediterranean" to "Mediterranean", "middle_eastern" to "Middle Eastern",
        "thai" to "Thai", "japanese" to "Japanese", "western" to "Western", "other" to "Other",
    )

    // MP-Q4/MP-21a: short conservative name lists, not a food composition database.
    internal val planningRestrictionWords = mapOf(
        "no_beef" to setOf("beef", "veal", "steak"),
        "no_pork" to setOf("pork", "bacon", "ham", "lard", "prosciutto", "salami", "pancetta"),
        "no_alcohol" to setOf("alcohol", "alcoholic", "beer", "wine", "rum", "vodka", "whisky", "whiskey", "brandy",
            "liqueur", "sake", "gin", "tequila", "sherry", "mirin", "cider"),
        "jain" to setOf("onion", "onions", "garlic", "potato", "potatoes", "carrot", "carrots",
            "beetroot", "beet", "radish", "ginger", "turnip", "yam", "shallot", "shallots", "leek", "leeks"),
    )
    internal val planningAnimalWords = mapOf(
        "egg" to setOf("egg", "eggs"),
        "dairy" to setOf("milk", "paneer", "cheese", "butter", "ghee", "yogurt", "yoghurt", "curd", "whey", "casein", "khoya", "mawa"),
        "meat" to setOf("beef", "veal", "pork", "mutton", "lamb", "bacon", "ham", "lard", "prosciutto", "pancetta", "venison"),
        "poultry" to setOf("chicken", "turkey", "duck"),
        "fish" to setOf("fish", "salmon", "tuna", "cod", "sardine", "sardines", "anchovy", "anchovies"),
        "shellfish" to setOf("shrimp", "prawn", "prawns", "crab", "lobster", "mussel", "mussels", "oyster", "oysters",
            "clam", "clams", "squid", "octopus", "scallop", "scallops"),
        "honey" to setOf("honey"),
    )
    internal val planningAnimalAllergens = mapOf(
        "dairy" to setOf("milk"), "egg" to setOf("egg"), "fish" to setOf("fish"),
        // The coarse shellfish tag cannot distinguish crustaceans from molluscs.
        "shellfish" to setOf("shellfish", "molluscs"),
    )
    internal val planningAllergenWords = mapOf(
        "peanuts" to setOf("peanut", "peanuts", "groundnut", "groundnuts"),
        "tree_nuts" to setOf("almond", "almonds", "cashew", "cashews", "walnut", "walnuts", "pistachio", "pistachios",
            "hazelnut", "hazelnuts", "pecan", "pecans", "macadamia"),
        "soy" to setOf("soy", "soya", "tofu", "edamame", "tempeh"),
        "sesame" to setOf("sesame", "tahini", "til"),
        "gluten" to setOf("wheat", "gluten", "barley", "rye", "seitan", "maida", "semolina"),
        "mustard" to setOf("mustard"), "celery" to setOf("celery", "celeriac"),
        "lupin" to setOf("lupin", "lupine"), "sulphites" to setOf("sulphite", "sulphites", "sulfite", "sulfites"),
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
    val mealSlots: Set<String> = PreferenceCatalog.mealSlots.keys,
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
