package com.piyushdoorwar.ahaarly.core.model

import java.time.Instant
import java.time.ZoneOffset

enum class MealType(val key: String, val label: String) {
    BREAKFAST("breakfast", "Breakfast"),
    LUNCH("lunch", "Lunch"),
    DINNER("dinner", "Dinner"),
    SNACK("snack", "Snack"),
    UNKNOWN("unknown", "Other");

    companion object {
        fun fromKey(key: String?): MealType = entries.firstOrNull { it.key == key } ?: UNKNOWN

        /** CF-15: the meals offered for a whole card, in the order of a day. */
        val choices = listOf(BREAKFAST, LUNCH, SNACK, DINNER)
    }
}

/**
 * What one Health Connect nutrition record will contain (HC-05). Core values are always
 * present; [nutrients] holds extras by catalog key, in the catalog unit, absent = unknown.
 */
data class FoodItem(
    val id: String,
    val name: String,
    val brand: String? = null,
    val quantity: Double,
    val unit: String,
    val mealType: MealType,
    val eatenAt: Instant,
    val eatenAtOffset: ZoneOffset,
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double?,
    val nutrients: Map<String, Double> = emptyMap(),
    val hcVersion: Long = 1,
) {
    /** Every nutrient value by catalog key, core included. */
    fun allValues(): Map<String, Double> = buildMap {
        put("kcal", kcal); put("protein_g", proteinG); put("carbs_g", carbsG)
        put("fat_g", fatG); fiberG?.let { put("fiber_g", it) }
        putAll(nutrients)
    }

    /** HC-05: record name, with the brand in brackets when there is one. */
    val recordName: String get() = if (brand.isNullOrBlank()) name else "$name ($brand)"
}

/** One value Health Connect would reject (HC-11). Never clamped, always shown. */
data class RangeViolation(val nutrient: Nutrient, val value: Double)

object NutritionRules {
    /** HC-11: every value must be a finite number within [0, max]. Unknown keys are ignored. */
    fun violations(item: FoodItem): List<RangeViolation> =
        item.allValues().mapNotNull { (key, value) ->
            val n = NutrientCatalog[key] ?: return@mapNotNull null
            if (value.isFinite() && value >= 0.0 && value <= n.max) null else RangeViolation(n, value)
        }
}
