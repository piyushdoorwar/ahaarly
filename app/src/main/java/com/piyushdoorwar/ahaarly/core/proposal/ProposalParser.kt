package com.piyushdoorwar.ahaarly.core.proposal

import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class EstimatedFood(
    val name: String,
    val quantity: Double,
    val unit: String,
    val meal: MealType,
    val kcal: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fibre: Double,
    val extras: Map<String, Double>,
    val confidence: String,
    val time: LocalTime?,
    val note: String?,
)

object ProposalParser {
    private val json = Json { ignoreUnknownKeys = true }

    /** CL-06: values stay in their catalog units and HC bounds are checked during review. */
    fun parse(input: String): List<EstimatedFood> = json.decodeFromString<Payload>(input).items.map { it ->
        require(it.name.isNotBlank() && it.unit.isNotBlank())
        require(it.confidence in setOf("low", "medium", "high"))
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
            rounded(it.kcal, 0), rounded(it.protein_g, 1), rounded(it.carbs_g, 1),
            rounded(it.fat_g, 1), rounded(it.fiber_g, 1), extras, it.confidence,
            time(it.eaten_at_local), it.note?.trim()?.takeIf(String::isNotBlank),
        )
    }

    private fun checked(value: Double): Double {
        require(value.isFinite() && value >= 0)
        return value
    }

    private fun rounded(value: Double, scale: Int): Double =
        BigDecimal.valueOf(checked(value)).setScale(scale, RoundingMode.HALF_UP).toDouble()

    private fun time(value: String?): LocalTime? {
        if (value == null) return null
        return try {
            LocalTime.parse(value, DateTimeFormatter.ISO_LOCAL_TIME)
        } catch (e: DateTimeParseException) {
            throw IllegalArgumentException("Invalid time in proposal", e)
        }
    }

    @Serializable private data class Payload(val items: List<Item>)
    @Serializable private data class Extra(val nutrient: String, val amount: Double)
    @Serializable private data class Item(
        val name: String,
        val quantity: Double,
        val unit: String,
        val meal_type: String,
        val kcal: Double,
        val protein_g: Double,
        val carbs_g: Double,
        val fat_g: Double,
        val fiber_g: Double,
        val extra_nutrients: List<Extra>,
        val confidence: String,
        val eaten_at_local: String? = null,
        val note: String? = null,
    )
}
