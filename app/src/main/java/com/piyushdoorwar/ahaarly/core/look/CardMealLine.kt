package com.piyushdoorwar.ahaarly.core.look

import com.piyushdoorwar.ahaarly.core.model.MealType

/** LK-113: whether a proposal card item shows its meal's name and icon. */
object CardMealLine {
    /**
     * False only when the card's meal control already names this item's meal, because every new row
     * shares it. With several meals, or no control on the card, each item shows its own.
     */
    fun shows(itemMeal: MealType, newMeals: List<MealType>, controlShown: Boolean): Boolean =
        !controlShown || newMeals.distinct().singleOrNull() != itemMeal
}
