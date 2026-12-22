package com.piyushdoorwar.ahaarly.core.model

internal data class FoodChange(val label: String, val saved: String?, val proposed: String?)

internal data class FoodChanges(val fields: List<FoodChange>, val checkServing: Boolean)

internal fun compareFood(saved: MyFood, proposed: MyFood): FoodChanges {
    fun serving(amount: Double?, unit: String?): String? =
        amount?.let { listOfNotNull(displayAmount(it, unit), unit).joinToString(" ") }

    val originalServing = serving(saved.portion, saved.unit)
    val newServing = serving(proposed.portion, proposed.unit)
    val nutrition = NutrientCatalog.all.mapNotNull { nutrient ->
        fun amount(food: MyFood) = food.nutrients[nutrient.key]?.let { "${displayAmount(it, nutrient.unit.symbol)} ${nutrient.unit.symbol}" }
        val label = if (nutrient.key == "kcal") "Calories" else nutrient.label
        FoodChange(label, amount(saved), amount(proposed)).takeIf { it.saved != it.proposed }
    }
    val details = listOf(
        FoodChange("Food name", saved.name, proposed.name),
        FoodChange("Brand", saved.brand, proposed.brand),
        FoodChange("Product size", saved.size, proposed.size),
        FoodChange("Aliases", saved.aliases.joinToString(", ").ifBlank { null }, proposed.aliases.joinToString(", ").ifBlank { null }),
        FoodChange("Serving size", originalServing, newServing),
        FoodChange("Serving equivalent", serving(saved.equivalent_amount, saved.equivalent_unit),
            serving(proposed.equivalent_amount, proposed.equivalent_unit)),
        FoodChange("Barcode", saved.barcode, proposed.barcode),
        FoodChange("Ingredients", saved.ingredients, proposed.ingredients),
    ).filter { it.saved != it.proposed }
    return FoodChanges(details + nutrition, originalServing != newServing && nutrition.isEmpty())
}
