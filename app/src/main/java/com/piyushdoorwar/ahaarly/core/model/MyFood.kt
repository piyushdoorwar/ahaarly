package com.piyushdoorwar.ahaarly.core.model

import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URI

@Serializable
enum class MyFoodSource {
    @SerialName("unknown") UNKNOWN,
    @SerialName("label_photo") LABEL_PHOTO,
    @SerialName("web_search") WEB_SEARCH,
    @SerialName("ai_estimate") AI_ESTIMATE,
    @SerialName("manual") MANUAL,
}

@Serializable
data class MyFood(
    val name: String? = null,
    val brand: String? = null,
    val size: String? = null,
    val aliases: List<String> = emptyList(),
    val portion: Double? = null,
    val unit: String? = null,
    val equivalent_amount: Double? = null,
    val equivalent_unit: String? = null,
    val nutrients: Map<String, Double> = emptyMap(),
    val barcode: String? = null,
    val source: MyFoodSource = MyFoodSource.UNKNOWN,
    val sourceUrl: String? = null,
    /** MF-19: Counts in hydration. On, Off, or Not set (null); never changes nutrients. */
    val counts_in_hydration: Boolean? = null,
    /** AW-13: the printed ingredients and allergen statements, up to 5,000 characters. Text only, never a verdict. */
    val ingredients: String? = null,
) {
    fun issues(): List<String> = buildList {
        if (name.isNullOrBlank()) add("Name")
        if (barcode != null && canonicalBarcode(barcode) != barcode) add("Barcode")
        if (!hasValidProvenance()) add("Source URL")
        if (!portion.positive() || unit.isNullOrBlank()) add("Reference portion")
        if (equivalent_unit != null || equivalent_amount != null) {
            if (!equivalent_amount.positive() || measure(equivalent_unit).group !in setOf("mass", "volume")) {
                add("Equivalent weight or volume")
            }
        }
        NutrientCatalog.required.filter { it.key !in nutrients }.forEach { add(it.label) }
        nutrients.forEach { (key, value) ->
            val nutrient = NutrientCatalog[key]
            if (nutrient == null || !value.isFinite() || value !in 0.0..nutrient.max) add(nutrient?.label ?: key)
        }
    }

    internal fun hasValidProvenance(): Boolean =
        if (source == MyFoodSource.WEB_SEARCH) isHttpsFoodSource(sourceUrl) else sourceUrl == null

    /** SC-16: ancillary edits retain provenance. Changing the product or nutrient values replaces it. */
    internal fun afterManualEdit(original: MyFood): MyFood =
        if (sameProductValues(original)) copy(source = original.source, sourceUrl = original.sourceUrl)
        else copy(source = MyFoodSource.MANUAL, sourceUrl = null)

    internal fun sameProductValues(other: MyFood): Boolean =
        name == other.name && brand == other.brand && size == other.size &&
            portion == other.portion && unit == other.unit && nutrients == other.nutrients

    /** SK-27: saved per serving or piece with no weight or volume, so g or mL amounts cannot convert. */
    val needsEquivalent: Boolean get() = !unit.isNullOrBlank() && measure(unit).group !in setOf("mass", "volume") &&
        !(equivalent_amount.positive() && measure(equivalent_unit).group in setOf("mass", "volume"))

    val label: String get() = listOfNotNull(name, brand, size).joinToString(" · ")
    val serving: String get() = if (portion == null || unit == null) "" else "${displayAmount(portion, unit)} $unit"
    val claudeServing: String get() = if (portion == null || unit == null) "" else "${claudeAmount(portion, unit)} $unit"

    /** SK-25: only a missing weight or volume has an equivalent the user can add. */
    fun missingEquivalentFor(reportedUnit: String): ServingMeasure? {
        val requested = ServingMeasure.entries.firstOrNull { it.group == measure(reportedUnit).group } ?: return null
        return requested.takeUnless { supportsEquivalent(it) }
    }

    fun supportsEquivalent(requested: ServingMeasure): Boolean = measure(unit).group == requested.group ||
        (equivalent_amount.positive() && measure(equivalent_unit).group == requested.group)

    /**
     * DH-38: the volume in mL of [amount] [reportedUnit] of this food, or null when it has no volume portion
     * (a weight-only food adds no drink row and no guess).
     */
    fun volumeMl(amount: Double, reportedUnit: String): Double? {
        if (!amount.positive() || reportedUnit.isBlank()) return null
        val intake = measure(reportedUnit)
        if (intake.group == "volume") return (amount * intake.factor).takeIf { it.isFinite() && it > 0 }
        val reference = when {
            measure(unit).group == "volume" && portion.positive() -> requireNotNull(portion) * measure(unit).factor
            equivalent_amount.positive() && measure(equivalent_unit).group == "volume" ->
                requireNotNull(equivalent_amount) * measure(equivalent_unit).factor
            else -> return null
        }
        val ratio = portionRatio(amount, reportedUnit) ?: return null
        return (ratio * reference).takeIf { it.isFinite() && it > 0 }
    }

    /** DH-38: a volume portion exists (reference in mL or L, or a volume equivalent). */
    val hasVolumePortion: Boolean get() = (measure(unit).group == "volume" && portion.positive()) ||
        (equivalent_amount.positive() && measure(equivalent_unit).group == "volume")

    fun scale(amount: Double, reportedUnit: String): Map<String, Double>? {
        val ratio = portionRatio(amount, reportedUnit) ?: return null
        return nutrients.mapValues { (_, value) -> value * ratio }.takeIf { it.values.all(Double::isFinite) }
    }

    internal fun portionRatio(amount: Double, reportedUnit: String, allowNamedServing: Boolean = true): Double? {
        if (!amount.positive() || !portion.positive() || unit.isNullOrBlank() || reportedUnit.isBlank()) return null
        val reference = measure(unit)
        val intake = measure(reportedUnit)
        val ratio = when {
            reference.group == intake.group -> amount * intake.factor / (requireNotNull(portion) * reference.factor)
            allowNamedServing && intake.group in setOf("serving", "portion") && reference.group !in setOf("mass", "volume") -> amount
            equivalent_amount.positive() && measure(equivalent_unit).group == intake.group ->
                amount * intake.factor / (requireNotNull(equivalent_amount) * measure(equivalent_unit).factor)
            else -> return null
        }
        return ratio.takeIf { it.isFinite() && it > 0 }
    }
}

internal fun isHttpsFoodSource(value: String?): Boolean {
    if (value == null || value.length > 2048) return false
    val uri = runCatching { URI(value) }.getOrNull() ?: return false
    return uri.scheme.equals("https", ignoreCase = true) && uri.host?.contains('.') == true && uri.userInfo == null
}

enum class ServingMeasure(internal val group: String, val label: String) {
    WEIGHT("mass", "weight"), VOLUME("volume", "volume"),
}

private data class Measure(val group: String, val factor: Double)

private fun measure(unit: String?): Measure {
    val word = folded(unit.orEmpty())
    return when (word) {
        "g", "gram", "grams" -> Measure("mass", 1.0)
        "kg", "kilogram", "kilograms" -> Measure("mass", 1000.0)
        "mg", "milligram", "milligrams" -> Measure("mass", 0.001)
        "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> Measure("volume", 1.0)
        "l", "liter", "liters", "litre", "litres" -> Measure("volume", 1000.0)
        else -> Measure(if (word.endsWith("sses") || word.endsWith("ches") || word.endsWith("xes")) word.dropLast(2)
            else word.removeSuffix("s"), 1.0)
    }
}

/** The mL an amount states by its own unit, or null when the unit is not a volume. */
internal fun unitVolumeMl(amount: Double, unit: String): Double? =
    measure(unit).takeIf { it.group == "volume" }?.let { amount * it.factor }

private val diacritics = Regex("\\p{M}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")
fun folded(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(diacritics, "").lowercase(Locale.ROOT).replace(separators, " ").trim()

/** ND-01: display text for [value] in [unit]; no unit means a quantity (at most 2 decimals). */
fun displayAmount(value: Double, unit: String? = null): String =
    com.piyushdoorwar.ahaarly.core.format.Numbers.text(value, unit)

/** [displayAmount] for text Claude reads: the same rounding, independent of the phone's locale. */
fun claudeAmount(value: Double, unit: String? = null): String =
    com.piyushdoorwar.ahaarly.core.format.Numbers.forClaude(value, unit)

private fun Double?.positive() = this != null && isFinite() && this > 0

data class FoodReference(val id: String, val food: MyFood)

object MyFoodMatcher {
    const val LIMIT = 40

    fun tokens(text: String): Set<String> = folded(text).split(' ')
        .filter { it.length > 1 }.map { it.removeSuffix("s") }.toSet()

    fun matches(foods: List<FoodReference>, text: String): List<FoodReference> {
        val sorted = foods.sortedBy(FoodReference::id)
        if (sorted.size <= LIMIT) return sorted
        val context = tokens(text)
        return sorted.map { ref ->
            val food = ref.food
            ref to tokens(listOf(food.label, food.aliases.joinToString(" ")).joinToString(" ")).count { it in context }
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(LIMIT).map { it.first }
    }

    /** LT-05: a short stable ref for a saved food, the first 8 characters of its ID. */
    fun ref(id: String): String = id.take(REF_LENGTH)
    const val REF_LENGTH = 8

    /** LT-05: accept a full ID or a short ref; null when it matches no food or more than one. */
    fun resolve(foods: Collection<FoodReference>, idOrRef: String?): FoodReference? {
        if (idOrRef.isNullOrBlank()) return null
        foods.firstOrNull { it.id == idOrRef }?.let { return it }
        return foods.filter { it.id.startsWith(idOrRef) }.singleOrNull()
    }

    /** LT-05: one cached line per food, short ref first. */
    fun contextLine(ref: FoodReference): String {
        val food = ref.food
        val equivalent = if (food.equivalent_amount != null) " = ${food.equivalent_amount} ${food.equivalent_unit}" else ""
        val fluid = when (food.counts_in_hydration) { true -> "counts in hydration"; false -> "not counted in hydration"; null -> "" }
        return listOf(ref(ref.id), food.label, food.claudeServing + equivalent, food.aliases.joinToString(", "), fluid)
            .filter(String::isNotBlank).joinToString(" | ")
    }

    /** LT-01: search_my_foods ranks by shared tokens, then by a substring match, best first. */
    fun search(foods: List<FoodReference>, query: String, limit: Int = 10): List<FoodReference> {
        val wanted = tokens(query)
        val phrase = folded(query).trim()
        if (wanted.isEmpty() && phrase.isEmpty()) return emptyList()
        return foods.sortedBy(FoodReference::id).map { ref ->
            val text = listOf(ref.food.label, ref.food.aliases.joinToString(" ")).joinToString(" ")
            val shared = tokens(text).count { it in wanted }
            ref to shared * 2 + if (phrase.isNotEmpty() && phrase in folded(text)) 3 else 0
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

}
