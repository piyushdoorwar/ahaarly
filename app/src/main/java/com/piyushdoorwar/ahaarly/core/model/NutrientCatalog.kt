package com.piyushdoorwar.ahaarly.core.model

/** Units the app and Claude use for nutrient amounts (spec 02, Nutrient catalog). */
enum class NutrientUnit(val symbol: String, val gramsPerUnit: Double) {
    KCAL("kcal", Double.NaN),
    G("g", 1.0),
    MG("mg", 1e-3),
    MCG("mcg", 1e-6),
}

/**
 * One loggable nutrient. [key] is what is stored and what Claude sends; [hcField] is the
 * `NutritionRecord` property it maps to; [max] is Health Connect's upper bound in this
 * nutrient's own unit (HC-11).
 */
data class Nutrient(
    val key: String,
    val label: String,
    val unit: NutrientUnit,
    val hcField: String,
    val core: Boolean,
    val max: Double,
)

/** The single list of nutrients (CLAUDE.md: never hard-code a nutrient list elsewhere). */
object NutrientCatalog {
    private const val LARGE_KCAL = 100_000.0
    private const val LARGE_G = 100_000.0
    private const val SMALL_G = 100.0

    private fun core(key: String, label: String, unit: NutrientUnit, hc: String, max: Double) =
        Nutrient(key, label, unit, hc, core = true, max = max)

    private fun extra(key: String, label: String, unit: NutrientUnit, hc: String, maxGrams: Double = SMALL_G) =
        Nutrient(
            key, label, unit, hc, core = false,
            max = if (unit == NutrientUnit.KCAL) LARGE_KCAL else maxGrams / unit.gramsPerUnit,
        )

    val all: List<Nutrient> = listOf(
        core("kcal", "Energy", NutrientUnit.KCAL, "energy", LARGE_KCAL),
        core("protein_g", "Protein", NutrientUnit.G, "protein", LARGE_G),
        core("carbs_g", "Carbohydrate", NutrientUnit.G, "totalCarbohydrate", LARGE_G),
        core("fat_g", "Fat", NutrientUnit.G, "totalFat", LARGE_G),
        core("fiber_g", "Fibre", NutrientUnit.G, "dietaryFiber", LARGE_G),

        extra("energy_from_fat", "Energy from fat", NutrientUnit.KCAL, "energyFromFat"),

        extra("sugar", "Sugar", NutrientUnit.G, "sugar", LARGE_G),
        extra("saturated_fat", "Saturated fat", NutrientUnit.G, "saturatedFat", LARGE_G),
        extra("trans_fat", "Trans fat", NutrientUnit.G, "transFat", LARGE_G),
        extra("monounsaturated_fat", "Monounsaturated fat", NutrientUnit.G, "monounsaturatedFat", LARGE_G),
        extra("polyunsaturated_fat", "Polyunsaturated fat", NutrientUnit.G, "polyunsaturatedFat", LARGE_G),
        extra("unsaturated_fat", "Unsaturated fat", NutrientUnit.G, "unsaturatedFat", LARGE_G),

        extra("cholesterol", "Cholesterol", NutrientUnit.MG, "cholesterol"),
        extra("sodium", "Sodium", NutrientUnit.MG, "sodium"),
        extra("potassium", "Potassium", NutrientUnit.MG, "potassium"),
        extra("calcium", "Calcium", NutrientUnit.MG, "calcium"),
        extra("iron", "Iron", NutrientUnit.MG, "iron"),
        extra("magnesium", "Magnesium", NutrientUnit.MG, "magnesium"),
        extra("phosphorus", "Phosphorus", NutrientUnit.MG, "phosphorus"),
        extra("zinc", "Zinc", NutrientUnit.MG, "zinc"),
        extra("copper", "Copper", NutrientUnit.MG, "copper"),
        extra("manganese", "Manganese", NutrientUnit.MG, "manganese"),
        extra("chloride", "Chloride", NutrientUnit.MG, "chloride"),
        extra("caffeine", "Caffeine", NutrientUnit.MG, "caffeine"),
        extra("vitamin_c", "Vitamin C", NutrientUnit.MG, "vitaminC"),
        extra("vitamin_e", "Vitamin E", NutrientUnit.MG, "vitaminE"),
        extra("niacin", "Niacin (B3)", NutrientUnit.MG, "niacin"),
        extra("pantothenic_acid", "Pantothenic acid (B5)", NutrientUnit.MG, "pantothenicAcid"),
        extra("riboflavin", "Riboflavin (B2)", NutrientUnit.MG, "riboflavin"),
        extra("thiamin", "Thiamin (B1)", NutrientUnit.MG, "thiamin"),
        extra("vitamin_b6", "Vitamin B6", NutrientUnit.MG, "vitaminB6"),

        extra("biotin", "Biotin (B7)", NutrientUnit.MCG, "biotin"),
        extra("chromium", "Chromium", NutrientUnit.MCG, "chromium"),
        extra("folate", "Folate", NutrientUnit.MCG, "folate"),
        extra("folic_acid", "Folic acid", NutrientUnit.MCG, "folicAcid"),
        extra("iodine", "Iodine", NutrientUnit.MCG, "iodine"),
        extra("molybdenum", "Molybdenum", NutrientUnit.MCG, "molybdenum"),
        extra("selenium", "Selenium", NutrientUnit.MCG, "selenium"),
        extra("vitamin_a", "Vitamin A", NutrientUnit.MCG, "vitaminA"),
        extra("vitamin_b12", "Vitamin B12", NutrientUnit.MCG, "vitaminB12"),
        extra("vitamin_d", "Vitamin D", NutrientUnit.MCG, "vitaminD"),
        extra("vitamin_k", "Vitamin K", NutrientUnit.MCG, "vitaminK"),
    )

    val byKey: Map<String, Nutrient> = all.associateBy { it.key }
    val extras: List<Nutrient> = all.filterNot { it.core }
    val required: List<Nutrient> = all.filter { it.core && it.key != "fiber_g" }

    operator fun get(key: String): Nutrient? = byKey[key]
}
