package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.folded
import kotlin.math.abs

/** PK-14: computed from the draft, never from Claude's questions. */
internal data class CaptureGap(val key: String, val label: String, val question: String, val photo: String? = null)

internal object CaptureQuestions {
    private const val BASIS = "basis"
    private const val NUTRIENT = "per_100."
    private val packAnswer = Regex("""^(?:(?:it(?:'s| is)|this is)\s+(?:the\s+)?)?([0-9]+(?:\.[0-9]+)?\s*(?:kg|g|ml|l))(?:\s+pack)?[.!]?$""", RegexOption.IGNORE_CASE)

    fun basis(food: MyFood): String? = listOf("g", "ml").firstOrNull { food.scale(100.0, it) != null }

    fun gaps(food: MyFood, includeBarcode: Boolean = true): List<CaptureGap> = buildList {
        val unit = basis(food)
        if (unit == null) add(CaptureGap(BASIS, "Nutrition basis", "Is the nutrition table per 100 g or per 100 ml?", "Photograph the nutrition table"))
        val values = unit?.let { food.scale(100.0, it) }.orEmpty()
        NutrientCatalog.required.forEach { nutrient ->
            if (values[nutrient.key]?.let { it.isFinite() && it in 0.0..nutrient.max } != true) {
                add(CaptureGap(NUTRIENT + nutrient.key, nutrient.label,
                    "What is the printed ${nutrient.label.lowercase()} per 100 ${unit ?: "g or ml"} (${nutrient.unit.symbol})?",
                    "Photograph the nutrition table"))
            }
        }
        if (food.name.isNullOrBlank()) add(CaptureGap("name", "Product name", "What is the product name?", "Photograph the front"))
        if (food.brand.isNullOrBlank()) add(CaptureGap("brand", "Brand", "What is the brand?", "Photograph the front"))
        if (food.size.isNullOrBlank()) add(CaptureGap("pack_size", "Pack size", "What is the pack size?", "Photograph the front"))
        if (includeBarcode && food.barcode == null) add(CaptureGap("barcode", "Barcode (optional)", "Scan the barcode to identify this pack."))
    }

    fun complete(food: MyFood): Boolean = gaps(food, includeBarcode = false).isEmpty() && food.issues().isEmpty()

    fun canChooseBasis(food: MyFood): Boolean = basis(food) == null && food.nutrients.isEmpty()

    /** Only a dedicated answer field or a narrowly recognized pack-size statement can set a user fact. */
    fun apply(food: MyFood, key: String, raw: String): MyFood? {
        if (gaps(food, includeBarcode = false).none { it.key == key }) return null
        val text = raw.trim()
        if (text.isBlank() || text.length > 200 || text.any { it.isISOControl() }) return null
        return when (key) {
            BASIS -> if (canChooseBasis(food) && text in setOf("g", "ml"))
                food.copy(portion = 100.0, unit = text, equivalent_amount = null, equivalent_unit = null,
                    source = MyFoodSource.MANUAL, sourceUrl = null) else null
            "name" -> food.copy(name = text)
            "brand" -> food.copy(brand = text)
            "pack_size" -> food.copy(size = text)
            else -> {
                if (!key.startsWith(NUTRIENT)) return null
                val nutrient = NutrientCatalog[key.removePrefix(NUTRIENT)] ?: return null
                val unit = basis(food) ?: return null
                val value = text.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..nutrient.max } ?: return null
                val ratio = food.portionRatio(100.0, unit) ?: return null
                val reference = (value / ratio).takeIf { it.isFinite() && it in 0.0..nutrient.max } ?: return null
                food.copy(nutrients = food.nutrients + (nutrient.key to reference), source = MyFoodSource.MANUAL, sourceUrl = null)
            }
        }
    }

    fun typedPackSize(text: String): String? = packAnswer.matchEntire(text.trim())?.groupValues?.get(1)
        ?.takeIf { parsePackMeasure(it) != null }

    fun hasManualNutrition(keys: Set<String>): Boolean = BASIS in keys || keys.any { it.startsWith(NUTRIENT) }

    /** PK-15: compare fixed user facts at their original basis; preserve them exactly on a match. */
    fun protect(old: MyFood, candidate: MyFood, keys: Set<String>): MyFood {
        fun fixed(key: String, previous: String?, next: String?): String? {
            if (key !in keys) return next
            require(next == null || folded(previous.orEmpty()) == folded(next)) { "$key: keep the user-provided value" }
            return previous
        }
        var result = candidate.copy(name = fixed("name", old.name, candidate.name),
            brand = fixed("brand", old.brand, candidate.brand), size = fixed("pack_size", old.size, candidate.size))
        if (hasManualNutrition(keys)) {
            val unit = requireNotNull(basis(old)) { "User-provided nutrition basis is missing" }
            require(basis(candidate) == unit) { "basis: keep the user-provided basis" }
            val oldValues = requireNotNull(old.scale(100.0, unit))
            val newValues = requireNotNull(candidate.scale(100.0, unit))
            val ratio = requireNotNull(candidate.portionRatio(100.0, unit))
            val values = result.nutrients.toMutableMap()
            keys.filter { it.startsWith(NUTRIENT) }.forEach { key ->
                val nutrient = key.removePrefix(NUTRIENT)
                val value = requireNotNull(oldValues[nutrient])
                require(newValues[nutrient]?.let { abs(it - value) <= 1e-6 } != false) { "$key: keep the user-provided value" }
                values[nutrient] = value / ratio
            }
            result = result.copy(nutrients = values, source = MyFoodSource.MANUAL, sourceUrl = null)
        }
        return result
    }
}
