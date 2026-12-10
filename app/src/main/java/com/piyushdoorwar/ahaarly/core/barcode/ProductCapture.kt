package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import java.util.Locale

/** PK-01: provenance belongs to each field, including each individual nutrient. */
internal enum class CaptureSource(val fixed: Boolean = false, val label: Boolean = false) {
    SCAN(fixed = true), PHOTO_BARCODE(fixed = true), CATALOG(fixed = true), MY_FOODS(fixed = true),
    OCR_RULES(label = true), CLAUDE_TEXT(label = true), CLAUDE_IMAGE(label = true), WEB_SEARCH, USER(fixed = true);

    val key: String get() = name.lowercase(Locale.ROOT)
}

internal data class Captured<T>(val value: T, val source: CaptureSource)
internal enum class CaptureBasis(val unit: String) { G("g"), ML("ml") }
internal data class CaptureMeasure(val amount: Double, val basis: CaptureBasis) {
    init { require(amount.isFinite() && amount > 0) }
}
internal data class CaptureReference(val amount: Double, val unit: String, val equivalent: CaptureMeasure? = null)
internal data class CaptureConflict(val field: String, val kept: Captured<*>, val incoming: Captured<*>)
internal data class CaptureMerge(val capture: ProductCapture, val conflicts: List<CaptureConflict>)

/** PK-01..03: one pack, independent of a chat, saved food or catalog submission. */
internal data class ProductCapture(
    val barcode: Captured<String>? = null,
    val name: Captured<String>? = null,
    val brand: Captured<String>? = null,
    val packSize: Captured<String>? = null,
    val basis: Captured<CaptureBasis>? = null,
    val per100: Map<String, Captured<Double>> = emptyMap(),
    val servingSize: Captured<CaptureMeasure>? = null,
    val ingredients: Captured<String>? = null,
    val fssai: Captured<String>? = null,
) {
    init {
        require(barcode == null || canonicalBarcode(barcode.value) == barcode.value)
        require(listOf(name, brand, packSize, ingredients, fssai).all { it == null || it.value.isNotBlank() })
        require(per100.all { (key, fact) -> NutrientCatalog[key]?.let { fact.value in 0.0..it.max } == true })
    }

    /** PK-02: return fixed facts and explicit conflicts instead of silently replacing them. */
    fun merge(incoming: ProductCapture): CaptureMerge {
        // A second valid barcode identifies a different pack; never mix its fields into this one.
        if (barcode != null && incoming.barcode != null && barcode.value != incoming.barcode.value) {
            return CaptureMerge(this, listOf(CaptureConflict("barcode", barcode, incoming.barcode)))
        }
        val conflicts = mutableListOf<CaptureConflict>()
        fun <T> mergeField(key: String, old: Captured<T>?, next: Captured<T>?): Captured<T>? {
            if (next == null) return old
            if (old == null) return next
            if (old.source.fixed) {
                if (old.value != next.value) conflicts += CaptureConflict(key, old, next)
                return old
            }
            return next
        }
        // Per-100 values of unlike dimensions must never be combined, even if neither basis is fixed.
        val differentBasis = basis != null && incoming.basis != null && basis.value != incoming.basis.value
        val mergedBasis = if (differentBasis) {
            conflicts += CaptureConflict("basis", requireNotNull(basis), requireNotNull(incoming.basis))
            basis
        } else mergeField("basis", basis, incoming.basis)
        val nutrients = if (differentBasis) per100 else (per100.keys + incoming.per100.keys).associateWith { key ->
            requireNotNull(mergeField("per_100.$key", per100[key], incoming.per100[key]))
        }
        val capture = ProductCapture(
            barcode = mergeField("barcode", barcode, incoming.barcode),
            name = mergeField("name", name, incoming.name), brand = mergeField("brand", brand, incoming.brand),
            packSize = mergeField("pack_size", packSize, incoming.packSize), basis = mergedBasis, per100 = nutrients,
            servingSize = mergeField("serving_size", servingSize, incoming.servingSize),
            ingredients = mergeField("ingredients", ingredients, incoming.ingredients),
            fssai = mergeField("fssai", fssai, incoming.fssai),
        )
        return CaptureMerge(capture, conflicts)
    }

    /** PK-08: prefer a printed serving, then one measurable pack, then the per-100 basis. */
    fun reference(): CaptureReference? {
        val dimension = basis?.value ?: return null
        servingSize?.value?.takeIf { it.basis == dimension }?.let { return CaptureReference(1.0, "serving", it) }
        packSize?.value?.let(::parsePackMeasure)?.takeIf { it.basis == dimension }?.let {
            return CaptureReference(1.0, "pack", it)
        }
        return CaptureReference(100.0, dimension.unit)
    }

    /** PK-03: the only available nutrition amounts are per 100, so their basis must be known to save. */
    fun missingToSave(): List<String> = buildList {
        if (basis == null) add("basis")
        NutrientCatalog.required.filter { it.key !in per100 }.forEach { add("per_100.${it.key}") }
        if (name == null) add("name")
        if (brand == null) add("brand")
        if (packSize == null) add("pack_size")
    }

    val completeToSave: Boolean get() = missingToSave().isEmpty() && reference() != null
    val completeToShare: Boolean get() = completeToSave && barcode != null &&
        NutrientCatalog.required.all { per100[it.key]?.source?.label == true }

    companion object {
        fun decodedBarcode(raw: String, source: CaptureSource): Captured<String>? =
            canonicalBarcode(raw)?.let { Captured(it, source) }
    }
}

private val packMeasure = Regex("""^([0-9]+(?:\.[0-9]+)?)\s*(g|kg|ml|l)$""", RegexOption.IGNORE_CASE)
internal fun parsePackMeasure(text: String): CaptureMeasure? {
    val (number, unit) = packMeasure.matchEntire(text.trim())?.destructured ?: return null
    val amount = number.toDoubleOrNull() ?: return null
    val measure = unit.lowercase(Locale.ROOT)
    val scaled = amount * if (measure == "kg" || measure == "l") 1000 else 1
    return scaled.takeIf { it.isFinite() && it > 0 }?.let {
        CaptureMeasure(it, if (measure == "g" || measure == "kg") CaptureBasis.G else CaptureBasis.ML)
    }
}
