package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.allergen.IngredientText
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import kotlin.math.abs

/** LR-02..04: accept only an unambiguous, explicitly identified single per-100 column. */
internal data class LabelReading(val isLabel: Boolean, val capture: ProductCapture?, val reason: String) {
    val accepted: Boolean get() = capture != null
}

/**
 * LR-11: which of the four required nutrients a table's text shows, whether it names a basis, and whether
 * clear values contradict each other. Columns and units may still be unclear.
 */
internal data class TableCoverage(val found: Set<String>, val basisFound: Boolean, val energyFails: Boolean)

internal object LabelRules {
    private val anyBasis = Regex("""\bper\s*100\s*(?:g|gm|grams?|ml)\b|\bper\s+(?:serving|portion|pack)\b|प्रति\s*100\s*(?:ग्राम|ग्रा|मिली|मि)""", RegexOption.IGNORE_CASE)
    private val amounts = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(kcal|kj|mg|mcg|g)?(?![a-z])""", RegexOption.IGNORE_CASE)
    private val basis = Regex("""\bper\s*100\s*(g|ml)\b""", RegexOption.IGNORE_CASE)
    private val servingColumn = Regex("""\bper\s+(?:serving|portion|pack)\b""", RegexOption.IGNORE_CASE)
    private val serving = Regex("""^serving size\s*[:\-]?\s*([0-9]+(?:\.[0-9]+)?\s*(?:g|ml))\s*$""", RegexOption.IGNORE_CASE)
    private val pack = Regex("""^net\s*(?:weight|quantity|volume|content[s]?)\s*[:\-]?\s*([0-9]+(?:\.[0-9]+)?\s*(?:kg|g|ml|l))\s*$""", RegexOption.IGNORE_CASE)
    private val row = Regex("""^\s*(?:\((kcal|kj|g|mg|mcg)\)\s*)?[:\-]?\s*([0-9]+(?:\.[0-9]+)?)\s*(kcal|kj|g|mg|mcg)?\s*$""", RegexOption.IGNORE_CASE)
    private val numeric = Regex("""\d""")
    private val licence = Regex("""\bfssai\b[^\n\d]*([0-9]{14})(?!\d)""", RegexOption.IGNORE_CASE)
    // Added sugar has no separate NutrientCatalog key; it must never be used as total sugar.
    private val names = listOf(
        "energy from fat" to "energy_from_fat", "saturated fat" to "saturated_fat",
        "trans fat" to "trans_fat", "added sugars" to null, "added sugar" to null,
        "total sugars" to "sugar", "total sugar" to "sugar", "sugars" to "sugar", "sugar" to "sugar",
        "total carbohydrate" to "carbs_g", "carbohydrates" to "carbs_g", "carbohydrate" to "carbs_g",
        "dietary fibre" to "fiber_g", "dietary fiber" to "fiber_g", "fibre" to "fiber_g", "fiber" to "fiber_g",
        "total fat" to "fat_g", "protein" to "protein_g", "fat" to "fat_g", "sodium" to "sodium",
        "energy" to "kcal", "calories" to "kcal", "kcal" to "kcal", "kj" to "kcal", "urja" to "kcal",
        "ऊर्जा" to "kcal", "प्रोटीन" to "protein_g", "कार्बोहाइड्रेट" to "carbs_g", "वसा" to "fat_g",
        "शर्करा" to "sugar", "सोडियम" to "sodium",
    ).sortedByDescending { it.first.length }

    /**
     * RSI-04/06: detect independently readable, contradictory per-100 panels in
     * one OCR transcript. A multi-column or incomplete table is not proof of two
     * products: ordinary LR-06..08 fallback still applies in that case.
     */
    fun hasConflictingPanels(text: String): Boolean {
        val panels = mutableListOf<MutableList<String>>()
        for (line in text.lineSequence()) {
            if (basis.containsMatchIn(line)) panels.add(mutableListOf())
            panels.lastOrNull()?.add(line)
        }
        val captures = panels.mapNotNull { read(it.joinToString("\n")).capture }
        return conflictingCaptures(captures)
    }

    fun conflictingCaptures(captures: List<ProductCapture>): Boolean =
        captures.mapNotNull { it.basis?.value }.distinct().size > 1 ||
            captures.flatMap { it.per100.entries }.groupBy { it.key }.values.any { facts ->
                facts.map { it.value.value }.distinct().size > 1
            } ||
            captures.mapNotNull { it.packSize?.value?.let(::parsePackMeasure) }.distinct().size > 1

    private fun lines(text: String): List<String> = text.lineSequence().map { line -> line.trim().map { ch ->
        if (ch in '०'..'९') ('0'.code + ch.code - '०'.code).toChar() else ch
    }.joinToString("") }.filter(String::isNotBlank).toList()

    private fun named(line: String): Pair<String, String?>? = names.firstOrNull { (name, _) ->
        line.startsWith(name, ignoreCase = true) && line.getOrNull(name.length)?.let { !it.isLetter() } == true
    }

    /** A printed amount in the catalog's unit, or null when the unit does not fit the nutrient. */
    private fun amount(key: String, number: Double, printedUnit: String): Double? {
        val unit = NutrientCatalog[key]?.unit?.symbol ?: return null
        return when {
            printedUnit == unit -> number
            unit == "kcal" && printedUnit == "kj" -> number / 4.184
            unit == "mg" && printedUnit == "g" -> number * 1000
            unit == "g" && printedUnit == "mg" -> number / 1000
            else -> null
        }
    }

    private fun tolerates(energy: Double, estimated: Double) = abs(energy - estimated) <= maxOf(10.0, estimated * .10)

    /** LR-11, LR-12. A name with no number beside it, or only out-of-range numbers, is not found. */
    fun coverage(text: String): TableCoverage {
        val lines = lines(text)
        val required = NutrientCatalog.required.map { it.key }.toSet()
        val found = mutableSetOf<String>()
        val clear = mutableMapOf<String, MutableSet<Double?>>()
        for (line in lines) {
            val (name, key) = named(line) ?: continue
            if (key !in required || key == null) continue
            val max = NutrientCatalog[key]?.max ?: continue
            val printed = amounts.findAll(line.drop(name.length)).mapNotNull { match ->
                match.groupValues[1].toDoubleOrNull()?.let { it to match.groupValues[2].lowercase() }
            }.toList()
            if (printed.isEmpty()) continue
            val inRange = printed.any { (number, unit) ->
                (if (unit.isEmpty()) number else amount(key, number, unit) ?: number) in 0.0..max
            }
            if (!inRange) continue
            found += key
            // One clear value: a single number with a unit that fits, on the only line that names the nutrient.
            val single = row.matchEntire(line.drop(name.length))?.destructured?.let { (prefix, number, suffix) ->
                val unit = suffix.ifBlank { prefix }.lowercase().ifBlank {
                    when (name) { "kcal", "calories" -> "kcal"; "kj" -> "kj"; else -> "" }
                }
                number.toDoubleOrNull()?.let { amount(key, it, unit) }
            }
            clear.getOrPut(key) { mutableSetOf() } += single
        }
        val values = required.associateWith { clear[it]?.singleOrNull() }
        val energyFails = values.values.all { it != null } && !tolerates(values.getValue("kcal")!!,
            4 * values.getValue("protein_g")!! + 4 * values.getValue("carbs_g")!! + 9 * values.getValue("fat_g")!!)
        return TableCoverage(found, anyBasis.containsMatchIn(lines.joinToString("\n")), energyFails)
    }

    fun read(text: String): LabelReading {
        val lines = lines(text)
        val found = linkedMapOf<String, Double>()
        val detected = mutableSetOf<String>()
        var doubtful = false
        for (line in lines) {
            val (name, key) = named(line) ?: continue
            val tail = line.drop(name.length)
            if (key == null) continue
            if (!numeric.containsMatchIn(tail)) continue
            detected += key
            val parsed = row.matchEntire(tail)
            if (parsed == null) { doubtful = true; continue }
            val (prefixUnit, printed, suffixUnit) = parsed.destructured
            val printedUnit = (suffixUnit.ifBlank { prefixUnit }).lowercase().ifBlank {
                when (name) { "kcal", "calories" -> "kcal"; "kj" -> "kj"; else -> "" }
            }
            if (prefixUnit.isNotBlank() && suffixUnit.isNotBlank() && !prefixUnit.equals(suffixUnit, true)) {
                doubtful = true; continue
            }
            val nutrient = NutrientCatalog[key] ?: continue
            val number = printed.toDoubleOrNull() ?: continue
            val value = amount(key, number, printedUnit)
            if (value == null || !value.isFinite() || value !in 0.0..nutrient.max || key in found) {
                doubtful = true; continue
            }
            found[key] = value
        }
        val isLabel = "kcal" in detected && detected.count { it in setOf("protein_g", "carbs_g", "fat_g", "sugar", "sodium") } >= 2
        if (!isLabel) return LabelReading(false, null, "No nutrition table detected")
        val columns = basis.findAll(lines.joinToString("\n")).map { it.groupValues[1].lowercase() }.toList()
        if (columns.size != 1 || servingColumn.containsMatchIn(text) || doubtful)
            return LabelReading(true, null, "Unclear column or nutrient values")
        if (NutrientCatalog.required.any { it.key !in found }) return LabelReading(true, null, "Missing required nutrients")
        val estimated = 4 * found.getValue("protein_g") + 4 * found.getValue("carbs_g") + 9 * found.getValue("fat_g")
        // Conservative provisional tolerance; LR-10 requires calibration against real packs before release.
        if (!tolerates(found.getValue("kcal"), estimated))
            return LabelReading(true, null, "Energy and macros disagree")
        val dimension = if (columns.single() == "g") CaptureBasis.G else CaptureBasis.ML
        fun <T> fact(value: T?) = value?.let { Captured(it, CaptureSource.OCR_RULES) }
        val size = lines.mapNotNull { pack.matchEntire(it)?.groupValues?.get(1) }.distinct().singleOrNull()
        val servingSize = lines.mapNotNull { serving.matchEntire(it)?.groupValues?.get(1)?.let(::parsePackMeasure) }.distinct().singleOrNull()
        val capture = ProductCapture(basis = fact(dimension), per100 = found.mapValues { Captured(it.value, CaptureSource.OCR_RULES) },
            packSize = fact(size), servingSize = fact(servingSize),
            ingredients = fact(IngredientText.fromTranscript(text)),
            fssai = fact(licence.findAll(text).map { it.groupValues[1] }.distinct().singleOrNull()))
        return LabelReading(true, capture, "Read from label")
    }
}

/** PK-13: never overwrite existing product facts or guess a conversion between reference portions. */
internal fun ProductCapture.prefillFood(existing: MyFood): MyFood? {
    val ref = reference() ?: return null
    val dimension = basis?.value?.unit ?: return null
    val printed = per100.mapValues { it.value.value }
    val old = if (existing.nutrients.isEmpty()) emptyMap() else existing.scale(100.0, dimension) ?: return null
    if (old.any { (key, value) -> printed[key]?.let { abs(it - value) > 1e-6 } == true }) return null
    if (existing.size != null && packSize != null && existing.size != packSize.value &&
        parsePackMeasure(existing.size)?.let { it == parsePackMeasure(packSize.value) } != true) return null
    val factor = (ref.equivalent?.amount ?: ref.amount) / 100.0
    val source = if (old.isNotEmpty() && (existing.source != MyFoodSource.LABEL_PHOTO || old.keys.any { it !in printed })) MyFoodSource.MANUAL else MyFoodSource.LABEL_PHOTO
    return existing.copy(ingredients = existing.ingredients ?: ingredients?.value,
        size = existing.size ?: packSize?.value, portion = ref.amount, unit = ref.unit,
        equivalent_amount = ref.equivalent?.amount, equivalent_unit = ref.equivalent?.basis?.unit,
        nutrients = (printed + old).mapValues { it.value * factor }, source = source, sourceUrl = null)
}
