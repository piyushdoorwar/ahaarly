package com.piyushdoorwar.ahaarly.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Units the app and Claude use for nutrient amounts (spec 02, Nutrient catalog). */
@Serializable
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
    @Serializable
    private data class Definition(
        val key: String, val label: String, val unit: NutrientUnit, val hcField: String,
        val core: Boolean, val max: Double, val required: Boolean,
    )

    private val definitions = checkNotNull(NutrientCatalog::class.java.getResourceAsStream("/ahaarly-nutrients.json"))
        .bufferedReader().use { Json.decodeFromString<List<Definition>>(it.readText()) }

    val all: List<Nutrient> = definitions.map {
        Nutrient(it.key, it.label, it.unit, it.hcField, it.core, it.max)
    }

    val byKey: Map<String, Nutrient> = all.associateBy { it.key }
    val extras: List<Nutrient> = all.filterNot { it.core }
    val required: List<Nutrient> = definitions.filter { it.required }.map { byKey.getValue(it.key) }

    operator fun get(key: String): Nutrient? = byKey[key]

    /** Spec 13: the nutrition facts label. Main lines in label order, children indented under a parent. */
    val labelMain: List<LabelLine> = listOf(
        "fat_g" to listOf("saturated_fat", "trans_fat", "polyunsaturated_fat", "monounsaturated_fat", "unsaturated_fat"),
        "cholesterol" to emptyList(),
        "sodium" to emptyList(),
        "carbs_g" to listOf("fiber_g", "sugar"),
        "protein_g" to emptyList(),
    ).flatMap { (parent, children) ->
        listOf(LabelLine(byKey.getValue(parent), indented = false)) + children.map { LabelLine(byKey.getValue(it), indented = true) }
    }

    /** Spec 13: everything else below the heavy rule, in catalog order. Calories have their own line. */
    val labelRest: List<Nutrient> = all.filter { it.key != "kcal" && labelMain.none { line -> line.nutrient == it } }
}

data class LabelLine(val nutrient: Nutrient, val indented: Boolean)

/** Spec 13: calories from each macro (4, 4 and 9 kcal per gram) and their share of that sum. */
data class MacroShare(val nutrient: Nutrient, val grams: Double, val kcal: Double, val share: Double)

fun macroSplit(nutrients: Map<String, Double>): List<MacroShare> {
    val parts = listOf("protein_g" to 4.0, "carbs_g" to 4.0, "fat_g" to 9.0).map { (key, factor) ->
        val grams = nutrients[key] ?: 0.0
        Triple(NutrientCatalog[key]!!, grams, grams * factor)
    }
    val total = parts.sumOf { it.third }
    return parts.map { (nutrient, grams, kcal) -> MacroShare(nutrient, grams, kcal, if (total > 0) kcal / total else 0.0) }
}

/** LK-89 / UC-13: the error shown under a nutrient field whose value is not a number in range. */
fun nutrientRangeError(nutrient: Nutrient): String =
    "Enter ${nutrient.label.lowercase()} from 0 to " +
        "${com.piyushdoorwar.ahaarly.core.format.Numbers.text(nutrient.max, nutrient.unit.symbol, java.util.Locale.ROOT)} ${nutrient.unit.symbol}"
