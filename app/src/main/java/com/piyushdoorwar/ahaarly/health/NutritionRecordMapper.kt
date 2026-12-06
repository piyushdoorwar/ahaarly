package com.piyushdoorwar.ahaarly.health

import androidx.health.connect.client.records.MealType as HcMealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.NutrientUnit
import java.time.Duration

/** HC-05: one food item -> one NutritionRecord, upserted by client record id (HC-06). */
object NutritionRecordMapper {
    private val RECORD_LENGTH: Duration = Duration.ofMinutes(1)

    fun toRecord(item: FoodItem): NutritionRecord {
        val values = item.allValues()
        fun mass(hcField: String): Mass? {
            val n = NutrientCatalog.all.first { it.hcField == hcField }
            val v = values[n.key] ?: return null
            return Mass.grams(v * n.unit.gramsPerUnit)
        }
        fun energy(hcField: String): Energy? {
            val n = NutrientCatalog.all.first { it.hcField == hcField }
            check(n.unit == NutrientUnit.KCAL)
            return values[n.key]?.let(Energy::kilocalories)
        }
        return NutritionRecord(
            startTime = item.eatenAt,
            startZoneOffset = item.eatenAtOffset,
            endTime = item.eatenAt.plus(RECORD_LENGTH),
            endZoneOffset = item.eatenAtOffset,
            metadata = Metadata.manualEntry(clientRecordId = item.id, clientRecordVersion = item.hcVersion),
            name = item.recordName,
            mealType = mealType(item.mealType),
            energy = energy("energy"),
            energyFromFat = energy("energyFromFat"),
            protein = mass("protein"),
            totalCarbohydrate = mass("totalCarbohydrate"),
            totalFat = mass("totalFat"),
            dietaryFiber = mass("dietaryFiber"),
            sugar = mass("sugar"),
            saturatedFat = mass("saturatedFat"),
            transFat = mass("transFat"),
            monounsaturatedFat = mass("monounsaturatedFat"),
            polyunsaturatedFat = mass("polyunsaturatedFat"),
            unsaturatedFat = mass("unsaturatedFat"),
            cholesterol = mass("cholesterol"),
            sodium = mass("sodium"),
            potassium = mass("potassium"),
            calcium = mass("calcium"),
            iron = mass("iron"),
            magnesium = mass("magnesium"),
            phosphorus = mass("phosphorus"),
            zinc = mass("zinc"),
            copper = mass("copper"),
            manganese = mass("manganese"),
            chloride = mass("chloride"),
            caffeine = mass("caffeine"),
            vitaminC = mass("vitaminC"),
            vitaminE = mass("vitaminE"),
            niacin = mass("niacin"),
            pantothenicAcid = mass("pantothenicAcid"),
            riboflavin = mass("riboflavin"),
            thiamin = mass("thiamin"),
            vitaminB6 = mass("vitaminB6"),
            biotin = mass("biotin"),
            chromium = mass("chromium"),
            folate = mass("folate"),
            folicAcid = mass("folicAcid"),
            iodine = mass("iodine"),
            molybdenum = mass("molybdenum"),
            selenium = mass("selenium"),
            vitaminA = mass("vitaminA"),
            vitaminB12 = mass("vitaminB12"),
            vitaminD = mass("vitaminD"),
            vitaminK = mass("vitaminK"),
        )
    }

    fun mealType(m: MealType): Int = when (m) {
        MealType.BREAKFAST -> HcMealType.MEAL_TYPE_BREAKFAST
        MealType.LUNCH -> HcMealType.MEAL_TYPE_LUNCH
        MealType.DINNER -> HcMealType.MEAL_TYPE_DINNER
        MealType.SNACK -> HcMealType.MEAL_TYPE_SNACK
        MealType.UNKNOWN -> HcMealType.MEAL_TYPE_UNKNOWN
    }
}
