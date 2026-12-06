package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.core.model.MealType
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.serialization.json.Json

fun FoodEntry.foodItem(): FoodItem = FoodItem(
    id = id,
    name = name,
    brand = brand,
    quantity = quantity,
    unit = unit,
    mealType = MealType.fromKey(meal_type),
    eatenAt = Instant.ofEpochMilli(eaten_at),
    eatenAtOffset = ZoneOffset.ofTotalSeconds(eaten_at_offset),
    kcal = kcal,
    proteinG = protein_g,
    carbsG = carbs_g,
    fatG = fat_g,
    fiberG = fiber_g,
    nutrients = Json.decodeFromString(nutrients),
    hcVersion = hc_version,
)

fun FoodEntry.withItem(item: FoodItem): FoodEntry = copy(
    eaten_at = item.eatenAt.toEpochMilli(),
    eaten_at_offset = item.eatenAtOffset.totalSeconds,
    meal_type = item.mealType.key,
    name = item.name,
    brand = item.brand,
    quantity = item.quantity,
    unit = item.unit,
    kcal = item.kcal,
    protein_g = item.proteinG,
    carbs_g = item.carbsG,
    fat_g = item.fatG,
    fiber_g = item.fiberG,
    nutrients = Json.encodeToString(item.nutrients),
    updated_at = System.currentTimeMillis(),
)
