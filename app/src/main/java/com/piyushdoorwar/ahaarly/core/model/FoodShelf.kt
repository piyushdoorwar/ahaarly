package com.piyushdoorwar.ahaarly.core.model

import java.text.Collator
import java.util.Locale

/** MF-21: the order of saved foods in My Foods and in the picker. */
data class FoodShelf(val recent: List<FoodReference>, val all: List<FoodReference>) {
    companion object {
        const val FOODS_FOR_RECENT = 10
        const val RECENT = 5
        const val RECENT_DAYS = 30L

        /** [lastLogged] holds food IDs logged in the last [RECENT_DAYS] days, newest first. */
        fun arrange(foods: List<FoodReference>, lastLogged: List<String>, query: String, locale: Locale = Locale.getDefault()): FoodShelf {
            val names = Collator.getInstance(locale)
            val sorted = foods.sortedWith { a, b -> names.compare(a.food.name.orEmpty(), b.food.name.orEmpty()) }
            val wanted = folded(query).trim()
            if (wanted.isEmpty()) {
                val byId = foods.associateBy(FoodReference::id)
                val recent = if (foods.size < FOODS_FOR_RECENT) emptyList() else lastLogged.distinct().mapNotNull(byId::get).take(RECENT)
                return FoodShelf(recent, sorted)
            }
            // The sort is stable, so A to Z holds within each rank.
            return FoodShelf(emptyList(), sorted.mapNotNull { ref -> rank(ref.food, wanted)?.let { ref to it } }.sortedBy { it.second }.map { it.first })
        }

        /** Start of the name, then the start of any word, brand or alias, then anywhere; null for no match. */
        private fun rank(food: MyFood, wanted: String): Int? {
            val name = folded(food.name.orEmpty()).trim()
            val texts = listOf(name, folded(food.brand.orEmpty()), folded(food.label)) + food.aliases.map(::folded)
            return when {
                name.startsWith(wanted) -> 0
                texts.any { " $wanted" in " $it" } -> 1
                texts.any { wanted in it } || wanted in folded(food.label + " " + food.aliases.joinToString(" ")) -> 2
                else -> null
            }
        }
    }
}

/** MF-20: a new food that is already saved. Packaged items with a barcode keep PK-09. */
object SameFood {
    private fun key(text: String?) = folded(text.orEmpty()).trim()

    fun find(new: MyFood, saved: List<FoodReference>): FoodReference? = if (new.barcode != null || key(new.name).isEmpty()) null else saved.firstOrNull {
        key(it.food.name) == key(new.name) && key(it.food.brand) == key(new.brand) && key(it.food.size) == key(new.size)
    }

    fun line(prefix: String, food: MyFood): String =
        "$prefix: ${food.serving}" + food.nutrients["kcal"]?.let { ", ${displayAmount(it, "kcal")} kcal" }.orEmpty()

    /** What Update reviews: the new values, keeping what only the saved food knows. */
    fun update(saved: MyFood, new: MyFood): MyFood = new.copy(
        aliases = (saved.aliases + new.aliases).distinct(), barcode = saved.barcode,
        ingredients = new.ingredients ?: saved.ingredients, counts_in_hydration = new.counts_in_hydration ?: saved.counts_in_hydration,
        equivalent_amount = new.equivalent_amount ?: saved.equivalent_amount.takeIf { new.portion == saved.portion && new.unit == saved.unit },
        equivalent_unit = new.equivalent_unit ?: saved.equivalent_unit.takeIf { new.equivalent_amount == null && new.portion == saved.portion && new.unit == saved.unit },
    )
}
