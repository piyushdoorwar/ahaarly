package com.piyushdoorwar.ahaarly.core.barcode

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.piyushdoorwar.ahaarly.core.insight.LabelInsightsV2

@Serializable
internal data class CatalogDiscoveryRequest(val query: String, val labelIds: List<String>, val offset: Int = 0)

@Serializable
internal data class CatalogDiscoveryHit(
    val barcode: String, val name: String, val brand: String? = null, val quantity: String? = null,
    val basis: String? = null, val version: Int, val labelIds: List<String>, val incomplete: Boolean,
    /** SC-28: per-100 values; absent when the row has none. */
    val kcal: Double? = null,
    @SerialName("protein_g") val proteinG: Double? = null,
    @SerialName("carbs_g") val carbsG: Double? = null,
    @SerialName("fat_g") val fatG: Double? = null,
)

@Serializable
internal data class CatalogDiscoveryPage(
    val ruleset: String, val products: List<CatalogDiscoveryHit>,
    val examined: Int, val incomplete: Int, val nextOffset: Int? = null,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(body: String, request: CatalogDiscoveryRequest): CatalogDiscoveryPage {
            val page = json.decodeFromString<CatalogDiscoveryPage>(body)
            require(page.ruleset == LabelInsightsV2.rulesetId)
            require(page.examined in 0..100 && page.incomplete in 0..page.examined &&
                page.products.size <= minOf(20, page.examined))
            require(page.nextOffset == null || page.examined > 0 && page.nextOffset == request.offset + page.examined)
            require(page.products.all { hit ->
                canonicalBarcode(hit.barcode) == hit.barcode && hit.version > 0 &&
                    request.labelIds.all { it in hit.labelIds }
            })
            return page
        }
    }
}

internal data class CompactNutritionLabels(val visible: List<LabelInsightsV2.Threshold>,
    val moreConcerns: Int, val moreStrengths: Int)

internal fun compactNutritionLabels(ids: List<String>): CompactNutritionLabels {
    val ordered = LabelInsightsV2.thresholds().filter { it.id in ids }
        .sortedBy { if (it.kind == "warning") 0 else 1 }
    val visible = ordered.take(2)
    return CompactNutritionLabels(visible,
        ordered.drop(2).count { it.kind == "warning" }, ordered.drop(2).count { it.kind == "positive" })
}
