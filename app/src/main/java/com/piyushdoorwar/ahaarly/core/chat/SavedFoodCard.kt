package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodMatcher
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.core.format.Numbers

internal sealed interface SavedFoodCardMatch {
    data class Found(val ref: FoodReference) : SavedFoodCardMatch
    data class Rejected(val reason: String) : SavedFoodCardMatch
}

/** SK-61: exact identity only; search results are suggestions, never implicit matches. */
internal fun matchSavedFoodCard(query: String?, library: List<FoodReference>): SavedFoodCardMatch {
    val usable = library.filter { it.food.issues().isEmpty() }
    val raw = query?.trim().orEmpty()
    val key = folded(raw)
    val exactId = usable.filter { it.id == raw }
    val refs = if (raw.length == MyFoodMatcher.REF_LENGTH) usable.filter { MyFoodMatcher.ref(it.id) == raw } else emptyList()
    val matches = when {
        raw.isBlank() -> emptyList()
        exactId.isNotEmpty() -> exactId
        refs.isNotEmpty() -> refs
        key.isNotBlank() -> usable.filter { ref ->
            (listOfNotNull(ref.food.name) + ref.food.aliases).any { folded(it) == key }
        }
        else -> emptyList()
    }.distinctBy(FoodReference::id)
    if (matches.size == 1) return SavedFoodCardMatch.Found(matches.single())
    val candidates = matches.ifEmpty { MyFoodMatcher.search(usable, raw) }.take(10)
    val reason = if (matches.isEmpty()) "No exact saved food match. Ask the user or search_my_foods."
        else "Ambiguous saved food. Use ask_choice; do not choose a variant."
    return SavedFoodCardMatch.Rejected(reason + if (candidates.isEmpty()) "" else
        " Candidates: " + candidates.joinToString("; ") { MyFoodMatcher.contextLine(it) + " | full ID " + it.id })
}

/** SK-62: only present nutrients, in the catalog's canonical order. Zero is a known value. */
internal fun savedFoodValues(food: MyFood): List<Pair<String, String>> =
    (NutrientCatalog.all.filter { it.core } + NutrientCatalog.extras).mapNotNull { nutrient ->
        food.nutrients[nutrient.key]?.let { nutrient.label to Numbers.withUnit(it, nutrient.unit.symbol) }
    }

internal fun savedFoodCardText(food: MyFood): String =
    (listOf(food.label, "Per " + food.serving) + savedFoodValues(food).map { (label, value) -> "$label: $value" }).joinToString("\n")
