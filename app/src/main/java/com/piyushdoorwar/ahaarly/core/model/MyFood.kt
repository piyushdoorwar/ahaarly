package com.piyushdoorwar.ahaarly.core.model

import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.Serializable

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
) {
    fun issues(): List<String> = buildList {
        if (name.isNullOrBlank()) add("Name")
        if (barcode != null && canonicalBarcode(barcode) != barcode) add("Barcode")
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

    val label: String get() = listOfNotNull(name, brand, size).joinToString(" · ")
    val serving: String get() = if (portion == null || unit == null) "" else "${displayAmount(portion, unit)} $unit"

    fun scale(amount: Double, reportedUnit: String): Map<String, Double>? {
        if (!amount.positive() || !portion.positive() || unit.isNullOrBlank() || reportedUnit.isBlank()) return null
        val reference = measure(unit)
        val intake = measure(reportedUnit)
        val ratio = when {
            reference.group == intake.group -> amount * intake.factor / (requireNotNull(portion) * reference.factor)
            intake.group in setOf("serving", "portion") && reference.group !in setOf("mass", "volume") -> amount
            equivalent_amount.positive() && measure(equivalent_unit).group == intake.group ->
                amount * intake.factor / (requireNotNull(equivalent_amount) * measure(equivalent_unit).factor)
            else -> return null
        }
        return nutrients.mapValues { (_, value) -> value * ratio }.takeIf { it.values.all(Double::isFinite) }
    }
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

private val diacritics = Regex("\\p{M}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")
fun folded(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(diacritics, "").lowercase(Locale.ROOT).replace(separators, " ").trim()

/** ND-01: display text for [value] in [unit]; no unit means a quantity (at most 2 decimals). */
fun displayAmount(value: Double, unit: String? = null): String =
    com.piyushdoorwar.ahaarly.core.format.Numbers.text(value, unit)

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
        return listOf(ref(ref.id), food.label, food.serving + equivalent, food.aliases.joinToString(", "))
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

    /** Require a product clue when a plain name maps to several saved brands or sizes. */
    fun unresolvedVariants(selected: FoodReference, candidates: Collection<FoodReference>, recentText: String): List<String> {
        val food = selected.food
        val name = folded(food.name.orEmpty())
        val variants = candidates.filter { folded(it.food.name.orEmpty()) == name }
            .distinctBy { folded(it.food.brand.orEmpty()) to folded(it.food.size.orEmpty()) }
        if (variants.size < 2) return emptyList()
        val text = " ${folded(recentText)} "
        fun mentions(value: String?): Boolean = !value.isNullOrBlank() && " ${folded(value)} " in text
        val scores = variants.map { ref ->
            val product = ref.food
            ref to (listOf(product.brand, product.size).count(::mentions) + if (product.aliases.any(::mentions)) 2 else 0)
        }
        val max = scores.maxOf { it.second }
        val leaders = scores.filter { it.second == max }
        if (max > 0 && leaders.singleOrNull()?.first?.id == selected.id) return emptyList()
        return variants.map { it.food.label }
    }
}
