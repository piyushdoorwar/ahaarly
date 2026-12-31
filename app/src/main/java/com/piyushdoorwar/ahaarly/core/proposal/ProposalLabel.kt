package com.piyushdoorwar.ahaarly.core.proposal

import com.piyushdoorwar.ahaarly.core.barcode.ProductCapture
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.folded
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** PK-06: label facts are separate from the estimate of what was eaten. */
@Serializable
data class ProposalLabel(
    val name: String? = null,
    val brand: String? = null,
    val pack_size: String? = null,
    val serving_size: String? = null,
    val basis: String? = null,
    val per_100: List<LabelNutrient>? = null,
    val ingredients: String? = null,
    val fssai: String? = null,
) {
    fun values(): Map<String, Double> = per_100.orEmpty().associate { it.nutrient to it.amount }
}

@Serializable
data class LabelNutrient(val nutrient: String, val amount: Double)

private val measurePattern = Regex("""^([0-9]+(?:\.[0-9]+)?)\s*(g|kg|ml|l)$""", RegexOption.IGNORE_CASE)
private fun measure(text: String?, basis: String): Double? {
    val (number, unit) = measurePattern.matchEntire(text.orEmpty().trim())?.destructured ?: return null
    val value = number.toDoubleOrNull() ?: return null
    val factor = when (unit.lowercase(java.util.Locale.ROOT)) {
        basis -> 1.0
        "kg" -> if (basis == "g") 1000.0 else return null
        "l" -> if (basis == "ml") 1000.0 else return null
        else -> return null
    }
    return (value * factor).takeIf { it.isFinite() && it > 0 }
}

private fun samePack(left: String, right: String): Boolean = folded(left) == folded(right) ||
    listOf("g", "ml").any { basis -> measure(left, basis)?.let { it == measure(right, basis) } == true }

/** RSI-04/06 / PK-06: the current photo route has no per-row evidence association.
 * Even identical blocks cannot establish independently observed packs or portions. */
internal fun labelAssociationIssue(labels: List<ProposalLabel?>): com.piyushdoorwar.ahaarly.core.chat.SkillIssue? {
    if (labels.count { it != null } <= 1) return null
    return com.piyushdoorwar.ahaarly.core.chat.SkillIssue(
        "ambiguous_product", "items.label",
        "The attached evidence cannot be assigned to multiple product labels. Ask which pack and amount to review first; review other packs separately. Do not turn unresolved label facts into estimates.")
}

/** RSI-04/06: a label claim must not contradict the active pack's decoded identity
 * or readable local facts, even when the model's eaten amounts scale correctly. */
internal fun activeLabelProblems(label: ProposalLabel, barcode: String?, selected: MyFood?,
    captures: List<ProductCapture>): List<Pair<String, String>> = buildList {
    val expected = barcode?.let(::canonicalBarcode)
    val chosen = selected?.barcode?.let(::canonicalBarcode)
    if (expected != null && chosen != null && expected != chosen)
        add("my_food_id" to "the selected saved food has a different barcode from the attached product")
    captures.forEach { capture ->
        val basis = capture.basis?.value?.unit
        if (basis != null && label.basis != null && basis != label.basis)
            add("label.basis" to "contradicts the active photo's readable nutrition basis")
        if (basis != null && label.basis == basis) label.values().forEach { (key, value) ->
            capture.per100[key]?.let { observed ->
                if (!withinRounding(key, observed.value, value))
                    add("label.per_100.$key" to "contradicts the active photo's readable nutrition; review this product separately")
            }
        }
    }
}.distinct()

/** PK-06a: what the label gives for the eaten amount, or null when it cannot be scaled to it. */
internal fun labelEaten(label: ProposalLabel, quantity: Double, unit: String): Map<String, Double>? {
    val basis = label.basis?.takeIf { it == "g" || it == "ml" } ?: return null
    if (label.per_100.isNullOrEmpty()) return null
    val reference = MyFood(portion = 100.0, unit = basis, nutrients = label.values())
    val equivalent = when (unit.trim().lowercase(java.util.Locale.ROOT)) {
        "serving", "servings", "portion", "portions" -> measure(label.serving_size, basis)
        "pack", "packs", "packet", "packets", "bottle", "bottles", "can", "cans" -> measure(label.pack_size, basis)
        else -> null
    }
    return if (equivalent != null) reference.scale(quantity * equivalent, basis) else reference.scale(quantity, unit)
}

/**
 * PK-06a: the app does the label arithmetic. A value that is missing or within the limits becomes the
 * label's own; one further off is kept, so that [labelProblems] rejects it.
 */
internal fun EstimatedFood.withLabelValues(eaten: Map<String, Double>): EstimatedFood {
    fun own(key: String, value: Double?) = eaten[key]?.takeIf { value == null || withinSlip(key, it, value) } ?: value
    return copy(kcal = own("kcal", kcal), protein = own("protein_g", protein), carbs = own("carbs_g", carbs),
        fat = own("fat_g", fat), fibre = own("fiber_g", fibre),
        extras = extras + eaten.filterKeys { NutrientCatalog[it]?.core == false }.mapNotNull { (key, _) ->
            own(key, extras[key])?.let { key to it }
        })
}

/**
 * PK-06: an invalid block is rejected before any proposal reaches the review card. [estimated] is false when
 * [eaten] holds the app's stored values (a saved food or a catalog row), which must match within rounding.
 */
internal fun labelProblems(label: ProposalLabel, quantity: Double, unit: String, eaten: Map<String, Double>,
    fixed: MyFood?, hasPhoto: Boolean, estimated: Boolean = true): List<Pair<String, String>> = buildList {
    fun issue(field: String, reason: String) { add(field to reason) }
    if (!hasPhoto) issue("label", "only supply label facts read from an available pack photo; otherwise omit label")
    val identity = listOf("name" to label.name, "brand" to label.brand, "pack_size" to label.pack_size,
        "serving_size" to label.serving_size, "ingredients" to label.ingredients, "fssai" to label.fssai)
    if (identity.all { it.second == null } && label.per_100.isNullOrEmpty()) issue("label", "empty label; omit it")
    identity.forEach { (key, value) -> if (value != null && value.isBlank()) issue("label.$key", "omit unreadable fields") }
    val basis = label.basis
    if (basis != null && basis !in setOf("g", "ml")) issue("label.basis", "use g or ml")
    val seen = mutableSetOf<String>()
    label.per_100.orEmpty().forEach { (key, amount) ->
        val nutrient = NutrientCatalog[key]
        if (nutrient == null || !seen.add(key) || !amount.isFinite() || amount !in 0.0..nutrient.max)
            issue("label.per_100.$key", "use a unique catalog nutrient and a finite non-negative amount within its range")
    }
    if (seen.isNotEmpty() && basis !in setOf("g", "ml")) issue("label.basis", "per-100 values require g or ml")
    if (fixed != null) {
        listOf(Triple("name", fixed.name, label.name), Triple("brand", fixed.brand, label.brand),
            Triple("pack_size", fixed.size, label.pack_size)).forEach { (key, known, supplied) ->
            if (known != null && supplied != null && !(if (key == "pack_size") samePack(known, supplied) else folded(known) == folded(supplied)))
                issue("label.$key", "contradicts the fixed product fact; keep the known value")
        }
    }
    if (basis in setOf("g", "ml") && seen.isNotEmpty()) {
        val dimension = requireNotNull(basis)
        val scaled = labelEaten(label, quantity, unit)
        if (scaled == null) issue("label.per_100", "cannot scale to the eaten amount; provide a readable serving or pack measure, or use g/ml")
        else scaled.forEach { (key, expected) ->
            // PK-06a: a nutrient left out of the item is filled from the label, so it is not a problem.
            val actual = eaten[key] ?: return@forEach
            if (!(if (estimated) withinSlip(key, expected, actual) else withinRounding(key, expected, actual)))
                issue("label.per_100.$key", "does not scale to the proposed eaten value; correct the amount or nutrition")
        }
        if (fixed != null) {
            val known = fixed.scale(100.0, dimension)
            if (known == null) issue("label.basis", "cannot reconcile with the fixed product's reference portion")
            else label.values().forEach { (key, value) ->
                known[key]?.let { if (!withinRounding(key, it, value)) issue("label.per_100.$key", "contradicts fixed product nutrition") }
            }
        }
    }
}

/** PK-06a, Default: within 10% of the label's value, or 1 kcal or 0.5 of the unit when that is larger. */
private fun withinSlip(key: String, expected: Double, actual: Double): Boolean {
    val least = if (NutrientCatalog[key]?.unit?.symbol == "kcal") 1.0 else 0.5
    return expected.isFinite() && actual.isFinite() && abs(expected - actual) <= maxOf(expected * 0.10, least) + 1e-9
}

private fun withinRounding(key: String, expected: Double, actual: Double): Boolean {
    // ProposalParser rounds kcal to whole units and other nutrient amounts to one decimal.
    val tolerance = if (NutrientCatalog[key]?.unit?.symbol == "kcal") 0.5 else 0.05
    return expected.isFinite() && actual.isFinite() && abs(expected - actual) <= tolerance + 1e-9
}
