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
import java.time.OffsetDateTime
import kotlin.math.abs

/** HC-05: one food item -> one NutritionRecord, upserted by client record id (HC-06). */
object NutritionRecordMapper {
    private val RECORD_LENGTH: Duration = Duration.ofMinutes(1)

    data class RecordValues(
        val name: String,
        val time: OffsetDateTime,
        val meal: MealType,
        val nutrients: Map<String, Double>,
    )

    /** CF-11: the review and the actual write share the same record values. */
    fun review(item: FoodItem) = RecordValues(
        item.recordName, item.eatenAt.atOffset(item.eatenAtOffset), item.mealType, item.allValues(),
    )

    fun toRecord(item: FoodItem): NutritionRecord {
        val preview = review(item)
        val values = preview.nutrients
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
            startTime = preview.time.toInstant(),
            startZoneOffset = preview.time.offset,
            endTime = preview.time.plus(RECORD_LENGTH).toInstant(),
            endZoneOffset = preview.time.offset,
            metadata = Metadata.manualEntry(clientRecordId = item.id, clientRecordVersion = item.hcVersion),
            name = preview.name,
            mealType = mealType(preview.meal),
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

    /** DH-06: Preserve unknown fields and convert the remainder to catalog units. */
    fun readNutrients(record: NutritionRecord): Map<String, Double> {
        val masses = mapOf(
            "protein" to record.protein,
            "totalCarbohydrate" to record.totalCarbohydrate,
            "totalFat" to record.totalFat,
            "dietaryFiber" to record.dietaryFiber,
            "sugar" to record.sugar,
            "saturatedFat" to record.saturatedFat,
            "transFat" to record.transFat,
            "monounsaturatedFat" to record.monounsaturatedFat,
            "polyunsaturatedFat" to record.polyunsaturatedFat,
            "unsaturatedFat" to record.unsaturatedFat,
            "cholesterol" to record.cholesterol,
            "sodium" to record.sodium,
            "potassium" to record.potassium,
            "calcium" to record.calcium,
            "iron" to record.iron,
            "magnesium" to record.magnesium,
            "phosphorus" to record.phosphorus,
            "zinc" to record.zinc,
            "copper" to record.copper,
            "manganese" to record.manganese,
            "chloride" to record.chloride,
            "caffeine" to record.caffeine,
            "vitaminC" to record.vitaminC,
            "vitaminE" to record.vitaminE,
            "niacin" to record.niacin,
            "pantothenicAcid" to record.pantothenicAcid,
            "riboflavin" to record.riboflavin,
            "thiamin" to record.thiamin,
            "vitaminB6" to record.vitaminB6,
            "biotin" to record.biotin,
            "chromium" to record.chromium,
            "folate" to record.folate,
            "folicAcid" to record.folicAcid,
            "iodine" to record.iodine,
            "molybdenum" to record.molybdenum,
            "selenium" to record.selenium,
            "vitaminA" to record.vitaminA,
            "vitaminB12" to record.vitaminB12,
            "vitaminD" to record.vitaminD,
            "vitaminK" to record.vitaminK,
        )
        val energies = mapOf("energy" to record.energy, "energyFromFat" to record.energyFromFat)
        return buildMap {
            NutrientCatalog.all.forEach { nutrient ->
                val amount = if (nutrient.unit == NutrientUnit.KCAL) {
                    energies[nutrient.hcField]?.inKilocalories
                } else {
                    masses[nutrient.hcField]?.inGrams?.div(nutrient.unit.gramsPerUnit)
                }
                if (amount != null) put(nutrient.key, amount)
            }
        }
    }

    /** HC-16: Health Connect can normalize units during the round trip. */
    fun coreMatches(expected: FoodItem, stored: NutritionRecord): Boolean =
        sameAmount(expected.kcal, stored.energy?.inKilocalories) &&
            sameAmount(expected.proteinG, stored.protein?.inGrams) &&
            sameAmount(expected.carbsG, stored.totalCarbohydrate?.inGrams) &&
            sameAmount(expected.fatG, stored.totalFat?.inGrams) &&
            sameAmount(expected.fiberG, stored.dietaryFiber?.inGrams)

    /** RSI-05: a retry receipt must match the complete approved payload, not only macros. */
    internal fun receiptMatches(expected: FoodItem, stored: NutritionRecord): Boolean {
        val record = toRecord(expected)
        val actualValues = readNutrients(stored)
        val expectedValues = readNutrients(record)
        return stored.metadata.clientRecordId == expected.id &&
            stored.metadata.clientRecordVersion == expected.hcVersion &&
            stored.name == record.name && stored.mealType == record.mealType &&
            stored.startTime == record.startTime && stored.endTime == record.endTime &&
            stored.startZoneOffset == record.startZoneOffset && stored.endZoneOffset == record.endZoneOffset &&
            actualValues.keys == expectedValues.keys &&
            expectedValues.all { (key, amount) -> sameAmount(amount, actualValues[key]) }
    }

    private fun sameAmount(expected: Double?, actual: Double?): Boolean =
        if (expected == null) actual == null else actual != null && abs(expected - actual) <= 0.000001

    /** HC-19: the app meal for a Health Connect meal type. */
    fun mealOf(type: Int): MealType = when (type) {
        HcMealType.MEAL_TYPE_BREAKFAST -> MealType.BREAKFAST
        HcMealType.MEAL_TYPE_LUNCH -> MealType.LUNCH
        HcMealType.MEAL_TYPE_DINNER -> MealType.DINNER
        HcMealType.MEAL_TYPE_SNACK -> MealType.SNACK
        else -> MealType.UNKNOWN
    }

    fun mealType(m: MealType): Int = when (m) {
        MealType.BREAKFAST -> HcMealType.MEAL_TYPE_BREAKFAST
        MealType.LUNCH -> HcMealType.MEAL_TYPE_LUNCH
        MealType.DINNER -> HcMealType.MEAL_TYPE_DINNER
        MealType.SNACK -> HcMealType.MEAL_TYPE_SNACK
        MealType.UNKNOWN -> HcMealType.MEAL_TYPE_UNKNOWN
    }
}
