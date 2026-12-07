package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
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
    val stale: Boolean,
) {
    @Serializable
    data class Facts(
        val name: String? = null,
        val brand: String? = null,
        val quantity: String? = null,
        val basis: String? = null,
        val nutrients: Map<String, Double>? = null,
    )

    fun asFood(): MyFood {
        val unit = when (product.basis) {
            "100 g" -> "g"
            "100 mL" -> "ml"
            else -> null
        }
        val values = product.nutrients.orEmpty()
        val nutrients = buildMap {
            if (unit != null) {
                names.forEach { (upstream, internal) -> values[upstream]?.let { put(internal, it) } }
                (values["sodium"]?.times(1000) ?: values["salt"]?.times(400))?.let { put("sodium", it) }
            }
        }.filter { (key, value) -> NutrientCatalog[key]?.let { value in 0.0..it.max } == true }
        return MyFood(
            name = product.name, brand = product.brand, size = product.quantity,
            portion = unit?.let { 100.0 }, unit = unit, nutrients = nutrients, barcode = barcode,
        )
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val names = mapOf(
            "energy-kcal" to "kcal", "proteins" to "protein_g", "carbohydrates" to "carbs_g",
            "fat" to "fat_g", "fiber" to "fiber_g", "sugars" to "sugar",
            "saturated-fat" to "saturated_fat", "trans-fat" to "trans_fat",
        )

        fun decode(body: String, expectedCode: String): BarcodeProduct =
            json.decodeFromString<BarcodeProduct>(body).also { require(it.barcode == expectedCode) }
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
