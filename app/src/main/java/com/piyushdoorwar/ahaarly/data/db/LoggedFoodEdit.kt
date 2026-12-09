package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.folded
import kotlinx.serialization.json.Json

internal const val PROPOSAL_SUPERSEDED = "superseded"
internal const val PROPOSAL_TARGET_CHANGED = "target_changed"
internal const val EDIT_APPLIED = "edited"

internal class StaleFoodEdit : IllegalStateException()

internal data class ReviewedFoodEdit(val original: FoodEntry, val proposed: FoodEntry, val drink: DrinkEntry?)

internal fun DrinkEntry.editValues(): DrinkEntry = copy(status = DRINK_LOCAL, mayBeSynced = false, syncError = null)

internal fun replacementProblem(openProposal: String?, foodCount: Int, drinkCount: Int): String? = when {
    openProposal == null -> "replaces_open_proposal: no open proposal"
    foodCount == 0 && drinkCount == 0 -> "replaces_open_proposal: send the corrected items or drinks"
    else -> null
}

internal fun proposalStatus(foods: List<FoodEntry>, drinks: List<DrinkEntry>, resolution: String?): String = when {
    resolution != null || foods.isEmpty() && drinks.none { it.status != DRINK_DELETING } -> "discarded"
    foods.any { it.status == "proposed" } || drinks.any { it.status == DRINK_PROPOSED } -> "pending"
    else -> "confirmed"
}

internal fun FoodEntry.editOriginal(): FoodEntry? = edit_snapshot?.let { Json.decodeFromString<FoodEntry>(it) }

internal fun FoodEntry.matchesEditTarget(current: FoodEntry?): Boolean = current?.isLogged() == true && id == current.id &&
    hc_version == current.hc_version && applyLoggedEdit(current) == this

/** Copy the reviewed values while retaining the logged entry's identity and sync metadata. */
internal fun FoodEntry.applyLoggedEdit(proposed: FoodEntry): FoodEntry = copy(
    date = proposed.date, eaten_at = proposed.eaten_at, eaten_at_offset = proposed.eaten_at_offset,
    meal_type = proposed.meal_type, name = proposed.name, brand = proposed.brand, quantity = proposed.quantity,
    unit = proposed.unit, kcal = proposed.kcal, protein_g = proposed.protein_g, carbs_g = proposed.carbs_g,
    fat_g = proposed.fat_g, fiber_g = proposed.fiber_g, nutrients = proposed.nutrients,
    confidence = proposed.confidence, note = proposed.note, source = proposed.source,
    my_food_id = proposed.my_food_id, product_size = proposed.product_size,
)

internal fun FoodEntry.confirmedEdit(proposed: FoodEntry, now: Long): FoodEntry = applyLoggedEdit(proposed).copy(
    status = "confirmed", hc_version = hc_version + 1, sync_error = null, updated_at = now,
)

internal fun validateLoggedEdit(original: FoodEntry, proposed: FoodEntry, index: Int, userText: String): List<String> {
    val at = "items[$index]"
    val oldValues = original.foodItem().allValues()
    val newValues = proposed.foodItem().allValues()
    val user = folded(userText)
    val reason = folded(proposed.note.orEmpty())
    return buildList {
        for (key in oldValues.keys - newValues.keys) {
            val labels = listOfNotNull(NutrientCatalog[key]?.label, key, if (key == "fiber_g") "fibre" else null)
                .map(::folded)
            fun mentionsNutrient(text: String) = labels.any { " $it " in " $text " }
            val explicitlyRemoved = REMOVAL_WORD.containsMatchIn(user) && mentionsNutrient(user) && mentionsNutrient(reason)
            if (!explicitlyRemoved) add("$at.values.$key: removed; keep the logged value unless the user asked to remove it. " +
                "Logged value: ${oldValues.getValue(key)} ${NutrientCatalog[key]?.unit?.symbol.orEmpty()}")
        }
        val withEdit = original.applyLoggedEdit(proposed).copy(confidence = original.confidence, note = original.note,
            nutrients = original.nutrients)
        if (withEdit == original && oldValues == newValues) add("$at: no change from the logged entry")
    }
}

private val REMOVAL_WORD = Regex("\\b(remove|omit|clear|drop|delete|without|erase|unset)\\b")
