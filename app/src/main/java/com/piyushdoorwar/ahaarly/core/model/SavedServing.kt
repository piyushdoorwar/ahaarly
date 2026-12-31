package com.piyushdoorwar.ahaarly.core.model

import com.piyushdoorwar.ahaarly.core.text.TextLimit

internal enum class SavedServingIssue(val message: String) {
    DETAILS("Complete this food's required details in My Foods."),
    AMOUNT("Enter an amount eaten above 0, up to 100,000."),
    UNIT("Enter a unit."),
    MEASURE("Use the saved unit or its known weight or volume."),
    NUTRITION("Nutrition exceeds supported limits. Check the amount eaten."),
}

/** LK-27, CF-21, CF-23: the first reason an amount of a saved food cannot be logged, or null. */
internal fun savedServingIssue(food: MyFood, amount: Double?, unit: String): SavedServingIssue? {
    if (food.issues().isNotEmpty()) return SavedServingIssue.DETAILS
    if (amount == null || !TextLimit.validFoodAmount(amount)) return SavedServingIssue.AMOUNT
    if (unit.isBlank()) return SavedServingIssue.UNIT
    if (food.portionRatio(amount, unit.trim()) == null) return SavedServingIssue.MEASURE
    val values = food.scale(amount, unit.trim()) ?: return SavedServingIssue.NUTRITION
    return SavedServingIssue.NUTRITION.takeIf {
        values.any { (key, value) -> NutrientCatalog[key]?.let { value.isFinite() && value in 0.0..it.max } != true }
    }
}
