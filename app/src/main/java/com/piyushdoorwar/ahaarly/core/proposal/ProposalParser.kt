package com.piyushdoorwar.ahaarly.core.proposal

import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalTime
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class EstimatedFood(
    val name: String,
    val quantity: Double,
    val unit: String,
    val meal: MealType,
    val kcal: Double?,
    val protein: Double?,
    val carbs: Double?,
    val fat: Double?,
    val fibre: Double?,
    val extras: Map<String, Double>,
    val confidence: String,
    val time: LocalTime?,
    val note: String?,
    val foodDate: LocalDate?,
    val brand: String?,
    val size: String?,
    val myFoodId: String?,
)

object ProposalParser {
    private val json = Json { ignoreUnknownKeys = true }

    /** CL-06: values stay in their catalog units and HC bounds are checked during review. */
    fun parse(input: String): List<EstimatedFood> = json.decodeFromString<Payload>(input).items.mapIndexed { index, it ->
        // SK-11: each failure names the field so Claude can correct the call (SK-02).
        val at = "items[$index]"
        require(it.name.isNotBlank()) { "$at.name: missing" }
        require(it.unit.isNotBlank()) { "$at.unit: missing" }
        require(it.quantity.isFinite() && it.quantity > 0) { "$at.quantity: must be above 0" }
        require(it.confidence in setOf("low", "medium", "high")) { "$at.confidence: must be low, medium or high" }
        require(it.my_food_id != null || listOf(it.kcal, it.protein_g, it.carbs_g, it.fat_g).none { n -> n == null }) {
            "$at: kcal, protein_g, carbs_g and fat_g are required unless my_food_id is set"
        }
        val seen = hashSetOf<String>()
        val extras = buildMap {
            for (amount in it.extra_nutrients) {
                val nutrient = NutrientCatalog[amount.nutrient] ?: continue
                if (nutrient.core || !seen.add(nutrient.key)) continue
                put(nutrient.key, rounded(amount.amount, if (nutrient.key == "energy_from_fat") 0 else 1))
            }
        }
        EstimatedFood(
            it.name.trim(), checked(it.quantity), it.unit.trim(), MealType.fromKey(it.meal_type),
            it.kcal?.let { n -> rounded(n, 0) }, it.protein_g?.let { n -> rounded(n, 1) }, it.carbs_g?.let { n -> rounded(n, 1) },
            it.fat_g?.let { n -> rounded(n, 1) }, it.fiber_g?.let { n -> rounded(n, 1) }, extras, it.confidence,
            time(it.eaten_at_local), it.note?.trim()?.takeIf(String::isNotBlank),
            it.food_date?.let {
                try { LocalDate.parse(it) } catch (e: DateTimeParseException) { throw IllegalArgumentException("$at.food_date: use YYYY-MM-DD", e) }
            }, it.brand?.trim()?.takeIf(String::isNotBlank), it.product_size?.trim()?.takeIf(String::isNotBlank), it.my_food_id,
        )
    }

    fun drinks(input: String): List<DrinkProposal> = json.decodeFromString<Payload>(input).drinks

    private fun checked(value: Double): Double {
        require(value.isFinite() && value >= 0) { "numbers must be finite and not negative" }
        return value
    }

    private fun rounded(value: Double, scale: Int): Double =
        BigDecimal.valueOf(checked(value)).setScale(scale, RoundingMode.HALF_UP).toDouble()

    private fun time(value: String?): LocalTime? {
        if (value == null) return null
        return try {
            LocalTime.parse(value, DateTimeFormatter.ISO_LOCAL_TIME)
        } catch (e: DateTimeParseException) {
            throw IllegalArgumentException("eaten_at_local: use HH:mm", e)
        }
    }

    @Serializable private data class Payload(val items: List<Item>, val drinks: List<DrinkProposal> = emptyList())
    @Serializable private data class Extra(val nutrient: String, val amount: Double)
    @Serializable private data class Item(
        val name: String,
        val quantity: Double,
        val unit: String,
        val meal_type: String,
        val kcal: Double?,
        val protein_g: Double?,
        val carbs_g: Double?,
        val fat_g: Double?,
        val fiber_g: Double? = null,
        val extra_nutrients: List<Extra>,
        val confidence: String,
        val eaten_at_local: String? = null,
        val note: String? = null,
        val food_date: String? = null,
        val brand: String? = null,
        val product_size: String? = null,
        val my_food_id: String? = null,
    )
}
