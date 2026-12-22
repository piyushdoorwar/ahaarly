package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.allergen.IngredientText
import com.piyushdoorwar.ahaarly.core.lookup.WebFood
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.proposal.ProposalLabel
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** PK-07..09: validated label data, independent of the amount eaten. */
@Serializable
internal data class PackagedSave(val food: MyFood, val missing: List<String>, val barcodeFromPhoto: Boolean = false,
    val labelReader: String = "claude_image",
    /** LT-12a: the barcode the cited page showed, when it showed a valid one. */
    val pageBarcode: String? = null) {
    val complete: Boolean get() = missing.isEmpty() && food.issues().isEmpty()

    /** PK-06: a label object or the label rules read it, not a catalog row or a cited page. */
    val labelRead: Boolean get() = labelReader != WEB_READER && labelReader != CATALOG_READER

    companion object {
        /** LT-12a: a chat web result as a saved food, with the cited values per 100. [scanned] is the pack's own code. */
        fun fromWeb(found: WebFood, scanned: String?): PackagedSave? {
            val page = canonicalBarcode(found.barcode.filterNot(Char::isWhitespace))
            val food = MyFood(name = found.name.trim(), brand = found.brand.trim().takeIf(String::isNotBlank),
                size = found.size.trim().takeIf(String::isNotBlank), portion = 100.0, unit = found.basis,
                nutrients = found.per100, barcode = scanned ?: page, source = MyFoodSource.WEB_SEARCH,
                sourceUrl = found.sourceUrl)
            return food.takeIf { it.issues().isEmpty() }
                ?.let { PackagedSave(it, emptyList(), labelReader = WEB_READER, pageBarcode = page) }
        }

        fun fromLabel(label: ProposalLabel, barcode: String?, labelReader: String = "claude_image"): PackagedSave {
            val source = if (labelReader == "claude_text") CaptureSource.CLAUDE_TEXT else CaptureSource.CLAUDE_IMAGE
            fun <T> fact(value: T?) = value?.let { Captured(it, source) }
            val capture = ProductCapture(
                barcode = barcode?.let { ProductCapture.decodedBarcode(it, CaptureSource.PHOTO_BARCODE) },
                name = fact(label.name?.trim()), brand = fact(label.brand?.trim()), packSize = fact(label.pack_size?.trim()),
                basis = fact(CaptureBasis.entries.firstOrNull { it.unit == label.basis }),
                per100 = label.values().mapValues { Captured(it.value, source) },
                servingSize = fact(label.serving_size?.let(::parsePackMeasure)),
                ingredients = fact(label.ingredients?.trim()), fssai = fact(label.fssai?.trim()),
            )
            val ref = capture.reference()
            val factor = (ref?.equivalent?.amount ?: ref?.amount ?: 100.0) / 100.0
            val food = MyFood(name = capture.name?.value, brand = capture.brand?.value, size = capture.packSize?.value,
                portion = ref?.amount, unit = ref?.unit, equivalent_amount = ref?.equivalent?.amount,
                equivalent_unit = ref?.equivalent?.basis?.unit, nutrients = label.values().mapValues { it.value * factor },
                barcode = capture.barcode?.value, source = MyFoodSource.LABEL_PHOTO,
                ingredients = IngredientText.join(label.ingredients))
            return PackagedSave(food, capture.missingToSave(), barcodeFromPhoto = capture.barcode != null, labelReader = labelReader)
        }
    }
}

/** LT-12a: marks a capture made from a cited chat search rather than a label. */
internal const val WEB_READER = "web"

/**
 * PK-09: what the Update saved food comparison proposes for [saved]: the label's values, keeping what
 * the label does not carry (SK-18) and never changing Counts in hydration (DH-39).
 */
internal fun MyFood.asUpdateOf(saved: MyFood): MyFood = copy(
    aliases = (saved.aliases + aliases).distinct(),
    counts_in_hydration = saved.counts_in_hydration,
    ingredients = ingredients ?: saved.ingredients,
    barcode = barcode ?: saved.barcode,
)

/** LT-09: marks a capture filled from a catalog row. */
internal const val CATALOG_READER = "catalog"

/** MF-12/MF-18: what Save to My Foods does for an item from chat or the Food log. */
internal enum class SaveFromChat { ASSISTANT, GAP_EDITOR, ALREADY_SAVED, UPDATE_SAVED, REVIEW_MATCHES }

/**
 * MF-18: label facts the chat already read open the PK-10 gap editor, with no Claude call.
 * [linked] is the saved food the entry already points to, so no second food is made (PK-09).
 */
internal fun saveFromChatRoute(capture: PackagedSave?, state: String?, linked: Boolean,
    library: List<FoodReference>): SaveFromChat = when {
    capture == null || !capture.labelRead -> SaveFromChat.ASSISTANT
    linked -> if (state == "different") SaveFromChat.UPDATE_SAVED else SaveFromChat.ALREADY_SAVED
    capture.complete && capture.match(library).kind == PackagedMatchKind.AMBIGUOUS -> SaveFromChat.REVIEW_MATCHES
    else -> SaveFromChat.GAP_EDITOR
}

internal enum class PackagedMatchKind { NEW, MATCH, DIFFERENT, AMBIGUOUS }
internal data class PackagedMatch(val kind: PackagedMatchKind, val existing: FoodReference? = null, val attachBarcode: Boolean = false)

/** PK-09: exact barcode wins; identity alone never merges two different known barcodes. */
internal fun PackagedSave.match(library: List<FoodReference>): PackagedMatch {
    val barcode = food.barcode
    val byBarcode = library.filter { barcode != null && it.food.barcode == barcode }
    val identity = BarcodeNudges.key(food)
    val candidates = byBarcode.ifEmpty {
        library.filter { (barcode == null || it.food.barcode == null) && identity != null && BarcodeNudges.key(it.food) == identity }
    }
    if (candidates.size > 1) return PackagedMatch(PackagedMatchKind.AMBIGUOUS)
    val existing = candidates.singleOrNull() ?: return PackagedMatch(PackagedMatchKind.NEW)
    val basis = listOf("g", "ml").firstOrNull { food.scale(100.0, it) != null }
    val labelValues = basis?.let { food.scale(100.0, it) }
    val savedValues = basis?.let { existing.food.scale(100.0, it) }
    val agrees = labelValues != null && savedValues != null && labelValues.keys == savedValues.keys &&
        labelValues.all { (key, value) -> abs(value - savedValues.getValue(key)) <= (if (key == "kcal" || key == "energy_from_fat") 0.5 else 0.05) + 1e-9 }
    val sameIdentity = identity != null && identity == BarcodeNudges.key(existing.food)
    return if (agrees && sameIdentity) PackagedMatch(PackagedMatchKind.MATCH, existing,
        attachBarcode = barcode != null && existing.food.barcode == null)
    else PackagedMatch(PackagedMatchKind.DIFFERENT, existing)
}
