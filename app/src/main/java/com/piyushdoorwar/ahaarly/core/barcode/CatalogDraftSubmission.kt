package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.ServingMeasure
import com.piyushdoorwar.ahaarly.core.model.isHttpsFoodSource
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
    val barcodeMatch: String? = null,
    val labelReader: String? = null,
    val appVersion: String,
    val sourceUrl: String? = null,
    val capture: String? = null,
    /** LT-12a: whether the cited page showed this barcode; chat web drafts only. */
    val barcodeOnPage: Boolean? = null,
) {
    /** Compare only product facts, not historical reader/consent metadata. */
    internal fun matchesSavedFood(food: MyFood): Boolean {
        val current = when (source) {
            "label_photo" -> fromLabel(food, barcode, LabelBarcodeMatch.NOT_SEEN, appVersion)
            "web_search" -> fromWeb(food, appVersion)
            else -> null
        } ?: return false
        return current.copy(barcodeMatch = barcodeMatch, labelReader = labelReader, capture = capture,
            barcodeOnPage = barcodeOnPage) == this
    }

    companion object {
        private val sugarFreeName = Regex("\\bsugar[\\s-]*free\\b", RegexOption.IGNORE_CASE)

        /**
         * PK-17/17a/17b: label-derived product facts qualify once they meet what the catalog itself
         * requires (fromLabel); brand and pack size are sent when known. Seeding (SC-17) still needs
         * the complete capture.
         */
        fun automaticLabel(food: MyFood, barcode: String, match: LabelBarcodeMatch,
            version: String, reader: String?, capture: String): CatalogDraftSubmission? {
            if (capture !in setOf("chat", "my_foods", "seeding") ||
                reader !in setOf("ocr_rules", "claude_text", "claude_image")) return null
            if (capture == "seeding" && !CaptureQuestions.complete(food)) return null
            val checked = fromLabel(food, barcode, match, version) ?: return null
            if (capture == "seeding" && (checked.brand == null || checked.quantity == null)) return null
            return checked.copy(labelReader = reader, capture = capture)
        }

        /** PK-17b: saved label data with a barcode; historical reader/photo-match is unknown. */
        fun fromSavedLabel(food: MyFood, version: String): CatalogDraftSubmission? {
            val code = food.barcode ?: return null
            val draft = fromLabel(food, code, LabelBarcodeMatch.NOT_SEEN, version) ?: return null
            return draft.copy(labelReader = null, capture = null)
        }

        /** LT-12a: a food the chat's web search found, with the barcode it has now. */
        fun fromChatWeb(food: MyFood, pageBarcode: String?, version: String): CatalogDraftSubmission? =
            fromWeb(food, version)?.copy(capture = "chat", barcodeOnPage = food.barcode == pageBarcode)

        fun fromWeb(food: MyFood, version: String): CatalogDraftSubmission? {
            val code = food.barcode ?: return null
            if (food.source != MyFoodSource.WEB_SEARCH || !isHttpsFoodSource(food.sourceUrl) ||
                food.issues().isNotEmpty() || food.portion != 100.0 || food.unit !in setOf("g", "ml")) return null
            // The same nutrient/range/energy checks as label submissions.
            val checked = fromLabel(food.copy(source = MyFoodSource.LABEL_PHOTO, sourceUrl = null),
                code, LabelBarcodeMatch.NOT_SEEN, version) ?: return null
            return checked.copy(source = "web_search", sourceUrl = food.sourceUrl, barcodeMatch = null, labelReader = null)
        }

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
            // SC-09: sugar alcohols count as carbohydrate but carry little or no energy.
            val floor = if (sugarFreeName.containsMatchIn(name))
                4 * values.getValue("protein_g") + 9 * values.getValue("fat_g") else energy
            val kcal = values.getValue("kcal")
            if (kcal < floor - maxOf(25.0, floor * .25) || kcal > energy + maxOf(25.0, energy * .25)) return null
            if (basis == "g" && values.getValue("protein_g") + values.getValue("carbs_g") +
                values.getValue("fat_g") > 105) return null
            // Round after conversion so the same per-100 values stay stable on retries.
            val nutrients = values.mapValues { (_, amount) -> kotlin.math.round(amount * 1_000_000) / 1_000_000 }
            return CatalogDraftSubmission(barcode, name, food.brand?.trim()?.takeIf { it.length in 1..120 },
                food.size?.trim()?.takeIf { it.length in 1..80 }, basis, nutrients,
                source = "label_photo", barcodeMatch = match.value, labelReader = "claude_image", appVersion = version)
        }
    }
}
