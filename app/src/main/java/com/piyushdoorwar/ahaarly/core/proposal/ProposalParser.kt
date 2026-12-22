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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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
    val replacesEntryId: String? = null,
    val label: ProposalLabel? = null,
    /** LT-10: where the values came from; null on turns stored before it. */
    val basis: String? = null,
    val catalogBarcode: String? = null,
    val sourceUrl: String? = null,
)

object ProposalParser {
    private val json = Json { ignoreUnknownKeys = true }

    /** CL-06: values stay in their catalog units and HC bounds are checked during review. */
    fun parse(input: String): List<EstimatedFood> = payload(input).items.mapIndexed { index, it ->
        // SK-11: each failure names the field so Claude can correct the call (SK-02).
        val at = "items[$index]"
        require(it.name.isNotBlank()) { "$at.name: missing" }
        require(it.unit.isNotBlank()) { "$at.unit: missing" }
        require(it.quantity.isFinite() && it.quantity > 0) { "$at.quantity: must be above 0" }
        require(it.confidence in setOf("low", "medium", "high")) { "$at.confidence: must be low, medium or high" }
        // LT-09: a catalog item's numbers are the catalog's, filled by the app.
        require(it.my_food_id != null || it.basis == "catalog" || listOf(it.kcal, it.protein_g, it.carbs_g, it.fat_g).none { n -> n == null }) {
            "$at: kcal, protein_g, carbs_g and fat_g are required unless my_food_id is set"
        }
        fun nutrientAmount(value: Double, scale: Int) = if (it.replaces_entry_id == null) rounded(value, scale) else checked(value)
        val seen = hashSetOf<String>()
        val extras = buildMap {
            for (amount in it.extra_nutrients) {
                val nutrient = NutrientCatalog[amount.nutrient] ?: continue
                if (nutrient.core || !seen.add(nutrient.key)) continue
                put(nutrient.key, nutrientAmount(amount.amount, if (nutrient.key == "energy_from_fat") 0 else 1))
            }
        }
        EstimatedFood(
            it.name.trim(), checked(it.quantity), it.unit.trim(), MealType.fromKey(it.meal_type),
            it.kcal?.let { n -> nutrientAmount(n, 0) }, it.protein_g?.let { n -> nutrientAmount(n, 1) }, it.carbs_g?.let { n -> nutrientAmount(n, 1) },
            it.fat_g?.let { n -> nutrientAmount(n, 1) }, it.fiber_g?.let { n -> nutrientAmount(n, 1) }, extras, it.confidence,
            time(it.eaten_at_local), it.note?.trim()?.takeIf(String::isNotBlank),
            it.food_date?.let {
                try { LocalDate.parse(it) } catch (e: DateTimeParseException) { throw IllegalArgumentException("$at.food_date: use YYYY-MM-DD", e) }
            }, it.brand?.trim()?.takeIf(String::isNotBlank), it.product_size?.trim()?.takeIf(String::isNotBlank), it.my_food_id,
            it.replaces_entry_id, it.label, it.basis?.takeIf(String::isNotBlank),
            it.catalog_barcode?.trim()?.takeIf(String::isNotBlank),
            it.source_url?.trim()?.takeIf(String::isNotBlank),
        )
    }

    fun drinks(input: String): List<DrinkProposal> = payload(input).drinks

    fun replacesOpenProposal(input: String): Boolean = payload(input).replaces_open_proposal

    /**
     * SK-12: the model sometimes sends `items` or `drinks` as a JSON-encoded string of an array. A string that
     * parses to an array is used as that array; anything else is left alone so decoding fails with the usual
     * error and Claude is asked to correct the call (SK-02, SK-13), never silently dropped.
     */
    private fun payload(input: String): Payload {
        val root = runCatching { json.parseToJsonElement(input) }.getOrNull() as? JsonObject
            ?: return json.decodeFromString<Payload>(input)
        val fixed = JsonObject(root.mapValues { (key, value) ->
            if ((key == "items" || key == "drinks") && value is JsonPrimitive && value.isString)
                runCatching { json.parseToJsonElement(value.content) }.getOrNull()?.takeIf { it is JsonArray } ?: value
            else value
        })
        return json.decodeFromJsonElement(Payload.serializer(), fixed)
    }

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

    @Serializable private data class Payload(
        val items: List<Item>, val drinks: List<DrinkProposal> = emptyList(), val replaces_open_proposal: Boolean = false,
    )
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
        val replaces_entry_id: String? = null,
        val label: ProposalLabel? = null,
        val basis: String? = null,
        val catalog_barcode: String? = null,
        val source_url: String? = null,
    )
}
