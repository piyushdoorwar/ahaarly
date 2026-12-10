package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.ServingMeasure
import kotlinx.serialization.Serializable

internal enum class LabelBarcodeMatch(val value: String) {
    MATCHED("matched"), NOT_SEEN("not_seen"), MISMATCH("mismatch");

    companion object {
        fun check(expected: String, seen: Set<String>): LabelBarcodeMatch = when {
            seen.any { it != expected } -> MISMATCH
            expected in seen -> MATCHED
            else -> NOT_SEEN
        }
    }
}

/** SC-07: the upload contract includes product data only. */
@Serializable
internal data class CatalogDraftSubmission(
    val barcode: String,
    val name: String,
    val brand: String? = null,
    val quantity: String? = null,
    val basis: String,
    val nutrients: Map<String, Double>,
    val source: String,
    val barcodeMatch: String,
    val labelReader: String,
    val appVersion: String,
) {
    companion object {
        fun fromLabel(food: MyFood, barcode: String, match: LabelBarcodeMatch, version: String): CatalogDraftSubmission? {
            if (food.source != MyFoodSource.LABEL_PHOTO || food.barcode != barcode ||
                canonicalBarcode(barcode) != barcode || match == LabelBarcodeMatch.MISMATCH)
                return null
            val basis = when {
                food.supportsEquivalent(ServingMeasure.WEIGHT) -> "g"
                food.supportsEquivalent(ServingMeasure.VOLUME) -> "ml"
                else -> return null
            }
            val name = food.name?.trim()?.takeIf { it.length in 1..200 } ?: return null
            val values = food.scale(100.0, basis) ?: return null
            if (NutrientCatalog.required.any { it.key !in values } ||
                values.any { (key, amount) -> NutrientCatalog[key]?.let { amount in 0.0..it.max } != true }) return null
            val energy = 4 * values.getValue("protein_g") + 4 * values.getValue("carbs_g") + 9 * values.getValue("fat_g")
            if (kotlin.math.abs(values.getValue("kcal") - energy) > maxOf(25.0, energy * .25)) return null
            // Round after conversion so the same per-100 values stay stable on retries.
            val nutrients = values.mapValues { (_, amount) -> kotlin.math.round(amount * 1_000_000) / 1_000_000 }
            return CatalogDraftSubmission(barcode, name, food.brand?.trim()?.takeIf { it.length in 1..120 },
                food.size?.trim()?.takeIf { it.length in 1..80 }, basis, nutrients,
                source = "label_photo", barcodeMatch = match.value, labelReader = "claude_image", appVersion = version)
        }
    }
}
