package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.allergen.IngredientText

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.isHttpsFoodSource
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.insight.InsightClassification
import com.piyushdoorwar.ahaarly.core.insight.InsightInput
import com.piyushdoorwar.ahaarly.core.insight.InsightOrigin
import com.piyushdoorwar.ahaarly.core.insight.InsightV2Result
import com.piyushdoorwar.ahaarly.core.insight.LabelInsightsV2
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** BC-02 / PB-01: validate a retail GTIN before lookup or storage. */
fun canonicalBarcode(input: String): String? {
    val code = input.trim()
    if (code.length !in setOf(8, 12, 13, 14) || code.any { it !in '0'..'9' } || code.all { it == '0' }) {
        return null
    }
    val sum = code.dropLast(1).reversed().mapIndexed { index, digit ->
        digit.digitToInt() * if (index % 2 == 0) 3 else 1
    }.sum()
    return code.padStart(14, '0').takeIf { (10 - sum % 10) % 10 == code.last().digitToInt() }
}

@Serializable
internal data class BarcodeProduct(
    val barcode: String,
    val product: Facts,
    val version: Int,
    val source: String? = null,
    val sourceUrl: String? = null,
) {
    @Serializable
    data class Facts(
        val name: String? = null,
        val brand: String? = null,
        val quantity: String? = null,
        val basis: String? = null,
        val nutrients: Map<String, Double>? = null,
        val servingSize: String? = null,
        val nutritionClassification: String? = null,
        val nutritionClassificationEvidence: String? = null,
        val ingredients: String? = null,
    )

    /** LI-25a: calculate only against the current approved catalog response; never infer or persist classification. */
    fun nutritionInsights(): InsightV2Result? {
        val basis = product.basis ?: return null
        val nutrients = product.nutrients ?: return null
        val classification = if (product.nutritionClassificationEvidence.isNullOrBlank()) InsightClassification.UNKNOWN
            else when (product.nutritionClassification) {
                "food" -> InsightClassification.FOOD
                "drink" -> InsightClassification.DRINK
                "edible_oil_fat" -> InsightClassification.EDIBLE_OIL_FAT
                "special_purpose" -> InsightClassification.SPECIAL_PURPOSE
                else -> InsightClassification.UNKNOWN
            }
        val serving = singlePack.matchEntire(product.servingSize?.trim().orEmpty())?.let { match ->
            val (amount, unit) = match.destructured
            val factor = when (basis to unit.lowercase(java.util.Locale.ROOT)) {
                "g" to "g", "ml" to "ml" -> 1
                "g" to "kg", "ml" to "l" -> 1000
                else -> 0
            }
            (amount.toDoubleOrNull()?.times(factor))?.takeIf { it.isFinite() && it > 0 }
        }
        return LabelInsightsV2.evaluate(
            InsightInput(InsightOrigin.CATALOG, basis, nutrients, printedServing = serving), classification, version > 0)
    }

    fun asFood(): MyFood {
        val unit = product.basis?.takeIf { it == "g" || it == "ml" }
        val nutrients = if (unit == null) emptyMap() else product.nutrients.orEmpty().filter { (key, value) ->
            NutrientCatalog[key]?.let { value in 0.0..it.max } == true
        }
        val provenance = when {
            source == "label_photo" -> MyFoodSource.LABEL_PHOTO
            source == "web_search" && isHttpsFoodSource(sourceUrl) -> MyFoodSource.WEB_SEARCH
            else -> MyFoodSource.UNKNOWN
        }
        return MyFood(
            name = product.name, brand = product.brand, size = product.quantity,
            portion = unit?.let { 100.0 }, unit = unit, nutrients = nutrients, barcode = barcode,
            source = provenance, sourceUrl = sourceUrl.takeIf { provenance == MyFoodSource.WEB_SEARCH },
            ingredients = IngredientText.join(product.ingredients),
        )
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun decode(body: String, expectedCode: String): BarcodeProduct =
            json.decodeFromString<BarcodeProduct>(body).also { require(it.barcode == expectedCode && it.version > 0) }
    }
}

private val singlePack = Regex("""^([0-9]+(?:\.[0-9]+)?)\s*(g|kg|ml|l)$""", RegexOption.IGNORE_CASE)

/** BC-05: use a single-pack amount only if it matches the reference dimension. */
internal fun MyFood.defaultBarcodeAmount(): Double {
    val match = singlePack.matchEntire(size?.trim().orEmpty()) ?: return portion ?: 100.0
    val (amount, measure) = match.destructured
    val scale = when (unit?.lowercase()) {
        "g" -> when (measure.lowercase()) { "g" -> 1; "kg" -> 1000; else -> 0 }
        "ml" -> when (measure.lowercase()) { "ml" -> 1; "l" -> 1000; else -> 0 }
        else -> 0
    }
    return (amount.toDouble() * scale).takeIf { it.isFinite() && it > 0 } ?: portion ?: 100.0
}
