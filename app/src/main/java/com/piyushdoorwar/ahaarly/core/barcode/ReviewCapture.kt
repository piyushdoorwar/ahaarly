package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog

/** PK-10: recompute gaps after manual entry; an optional barcode never blocks saving. */
internal fun PackagedSave.withDetails(edited: MyFood): PackagedSave {
    val revised = edited.afterManualEdit(food)
    return PackagedSave(revised, revised.productGaps(), barcodeFromPhoto = barcodeFromPhoto && revised.barcode == food.barcode, labelReader = labelReader)
}

private fun MyFood.productGaps(): List<String> = buildList {
    if (portion == null || unit.isNullOrBlank()) add("reference portion")
    NutrientCatalog.required.filter { it.key !in nutrients }.forEach { add("per_100.${it.key}") }
    if (name.isNullOrBlank()) add("name")
    if (brand.isNullOrBlank()) add("brand")
    if (this@productGaps.size.isNullOrBlank()) add("pack_size")
    addAll(issues().filterNot { it == "Barcode" })
}.distinct()

/** PK-11: only explicit changes to product facts invalidate label provenance. */
internal fun PackagedSave.afterReview(
    name: String?, brand: String?, size: String?, identityChanged: Set<String>,
    quantity: Double, unit: String, eaten: Map<String, Double>, changedNutrients: Set<String>,
): PackagedSave {
    if (identityChanged.isEmpty() && changedNutrients.isEmpty()) return this
    var revised = food.copy(
        name = if ("name" in identityChanged) name else food.name,
        brand = if ("brand" in identityChanged) brand else food.brand,
        size = if ("pack_size" in identityChanged) size else food.size,
        source = MyFoodSource.MANUAL, sourceUrl = null,
    )
    if (changedNutrients.isNotEmpty()) {
        val ratio = food.portionRatio(quantity, unit, allowNamedServing = false)
            ?: if (unit.lowercase() in setOf("pack", "packs", "bottle", "bottles", "packet", "packets", "can", "cans")) {
                food.size?.let(::parsePackMeasure)?.let { food.portionRatio(quantity * it.amount, it.basis.unit) }
            } else null
        if (ratio != null && ratio.isFinite() && ratio > 0) {
            val values = food.nutrients.toMutableMap()
            changedNutrients.forEach { key ->
                val value = eaten[key]?.div(ratio)
                if (value == null) values.remove(key) else values[key] = value
            }
            revised = revised.copy(nutrients = values)
        } else {
            // No reliable conversion: use the reviewed eaten amount as a manual reference.
            // Do not promote previously missing, untouched estimates to known facts.
            revised = revised.copy(portion = quantity, unit = unit, equivalent_amount = null,
                equivalent_unit = null, nutrients = eaten.filterKeys { it in food.nutrients || it in changedNutrients })
        }
    }
    return PackagedSave(revised, revised.productGaps(), barcodeFromPhoto = barcodeFromPhoto && revised.barcode == food.barcode, labelReader = labelReader)
}
