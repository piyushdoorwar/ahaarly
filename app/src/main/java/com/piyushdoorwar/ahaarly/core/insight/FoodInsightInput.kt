package com.piyushdoorwar.ahaarly.core.insight

import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource

/** LI-01/02/06/16: no derived data stored. A barcode alone never promotes a known AI estimate.
 * A fresh, explicitly identified pack capture can use its printed serving equivalent;
 * a saved named serving is deliberately ineligible in v1. */
internal fun foodInsightInput(food: MyFood, capture: Boolean = false, catalog: Boolean = false,
    printedServing: Double? = null): InsightInput? {
    if (food.source == MyFoodSource.AI_ESTIMATE || !food.hasValidProvenance()) return null
    val linked = food.barcode?.let { canonicalBarcode(it) == it } == true
    val origin = when {
        catalog -> InsightOrigin.CATALOG
        capture && food.source in setOf(MyFoodSource.LABEL_PHOTO, MyFoodSource.WEB_SEARCH, MyFoodSource.MANUAL) -> InsightOrigin.PACK_LABEL
        linked -> InsightOrigin.BARCODE_LINKED_SAVED
        else -> return null
    }
    val unit = food.unit
    val reference = food.portion?.takeIf { it.isFinite() && it > 0 } ?: return null
    if (unit == "g" || unit == "ml") return InsightInput(origin, unit, food.nutrients,
        storedServing = reference, printedServing = printedServing)
    if (origin != InsightOrigin.PACK_LABEL) return null
    val basis = food.equivalent_unit?.takeIf { it == "g" || it == "ml" } ?: return null
    val equivalent = food.equivalent_amount?.takeIf { it.isFinite() && it > 0 } ?: return null
    // The capture pipeline distinguishes a printed "serving" from a net "pack".
    if (unit !in setOf("serving", "pack")) return null
    return InsightInput(origin, basis, food.nutrients, storedServing = equivalent,
        printedServing = printedServing ?: equivalent.takeIf { unit == "serving" })
}
