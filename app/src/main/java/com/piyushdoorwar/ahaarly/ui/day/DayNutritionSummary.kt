package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.isLogged

/** ND-03/TS-01/FL-14: both surfaces sum stored precision, never formatted values. */
internal data class DayNutritionSummary(val kcal: Double, val protein: Double, val carbs: Double, val fat: Double) {
    val grams get() = listOf(protein, carbs, fat)
    val macroEnergy get() = listOf(protein * 4, carbs * 4, fat * 9).map { it.coerceAtLeast(0.0) }
    val macroShares: List<Double> get() {
        val values = macroEnergy
        val total = values.sum()
        return if (total > 0) values.map { it / total } else listOf(0.0, 0.0, 0.0)
    }
}

internal fun dayNutritionSummary(rows: List<FoodEntry>): DayNutritionSummary {
    val logged = rows.filter(FoodEntry::isLogged)
    return DayNutritionSummary(logged.sumOf(FoodEntry::kcal), logged.sumOf(FoodEntry::protein_g),
        logged.sumOf(FoodEntry::carbs_g), logged.sumOf(FoodEntry::fat_g))
}

/** LK-115 (was FL-15): canonical meal order, chronological entries, no empty groups or proposed/deleting rows. */
internal fun foodLogMeals(rows: List<FoodEntry>): List<Pair<MealType, List<FoodEntry>>> {
    val byMeal = rows.filter(FoodEntry::isLogged).groupBy(FoodEntry::meal_type)
    return MealType.entries.mapNotNull { meal ->
        byMeal[meal.key]?.sortedWith(compareBy(FoodEntry::eaten_at, FoodEntry::id))?.let { meal to it }
    }
}
