package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.chat.AddedDrink
import com.piyushdoorwar.ahaarly.core.chat.ProposedFood
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.chat.UnlinkedDrink
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal data class CopiedProposal(val foods: List<FoodEntry>, val drinks: List<DrinkEntry>)

/** FU-04: only nutrition and serving values survive; every copy has a fresh identity. */
internal fun copyForReview(foods: List<FoodEntry>, drinks: List<DrinkEntry>, message: String,
    day: LocalDate, now: ZonedDateTime, newId: () -> String = RecordIds::new): CopiedProposal {
    val clock = now.toLocalTime()
    val consumed = if (day == DayBoundary.dayOf(now.toInstant(), now.zone)) now
        else ZonedDateTime.ofLocal(day.atTime(clock), now.zone, now.offset)
    val at = consumed.toInstant().toEpochMilli()
    val created = now.toInstant().toEpochMilli()
    val ids = foods.associate { it.id to newId() }
    return CopiedProposal(
        foods.map { row -> row.copy(id = ids.getValue(row.id), date = day.toString(), eaten_at = at,
            eaten_at_offset = consumed.offset.totalSeconds, proposal_message_id = message, status = "proposed",
            hc_record_id = null, hc_version = 1, synced_at = null, sync_error = null,
            created_at = created, updated_at = created, edit_snapshot = null) },
        drinks.map { row -> row.copy(id = newId(), date = day.toString(), consumedAt = at,
            offsetSeconds = consumed.offset.totalSeconds, foodEntryId = row.foodEntryId?.let(ids::getValue),
            proposalMessageId = message, status = DRINK_PROPOSED, syncVersion = 1, mayBeSynced = false, syncError = null) },
    )
}

/** DH-38: the linked drink for each proposed food whose saved food counts in hydration, with the food's index. */
internal fun savedFluidDrinks(rows: List<FoodEntry>, saved: List<FoodReference>, message: String,
    newId: () -> String = RecordIds::new): List<Pair<Int, DrinkEntry>> = rows.mapIndexedNotNull { index, row ->
    val food = saved.firstOrNull { it.id == row.my_food_id }?.food?.takeIf { it.counts_in_hydration == true }
    val ml = food?.volumeMl(row.quantity, row.unit)?.takeIf(::validDrinkMl) ?: return@mapIndexedNotNull null
    index to DrinkEntry(newId(), row.date, row.eaten_at, row.eaten_at_offset, row.name, false, ml,
        row.id, message, DRINK_PROPOSED)
}

/**
 * DH-35b: the linked drinks Claude left out of the proposal [rows] and [drinks] answering [message].
 * [replacedRows] and [replacedDrinks] are what the card it replaces still shows.
 */
internal fun missingDrinks(rows: List<FoodEntry>, drinks: List<DrinkEntry>, saved: List<FoodReference>, message: String,
    replacedRows: List<FoodEntry> = emptyList(), replacedDrinks: List<DrinkEntry> = emptyList(),
    newId: () -> String = RecordIds::new): List<DrinkEntry> {
    fun proposed(row: FoodEntry, linked: List<DrinkEntry>) = ProposedFood(row.name, row.quantity, row.unit,
        saved.firstOrNull { it.id == row.my_food_id }?.food?.counts_in_hydration,
        row.edit_snapshot == null && linked.none { it.foodEntryId == row.id })
    val ids = rows.map { it.id }.toSet()
    return AddedDrink.missing(
        rows.map { proposed(it, drinks) },
        drinks.filter { it.foodEntryId == null || it.foodEntryId !in ids }
            .map { UnlinkedDrink(it.label, it.plainWater, it.volumeMl) },
        message,
        replacedRows.filter { row -> replacedDrinks.none { it.foodEntryId == row.id } }.map { proposed(it, replacedDrinks) },
    ).map { missing ->
        val row = rows[missing.foodIndex]
        DrinkEntry(newId(), row.date, row.eaten_at, row.eaten_at_offset, row.name.take(80), missing.plainWater,
            missing.volumeMl, row.id, row.proposal_message_id, DRINK_PROPOSED)
    }
}

internal fun copiedFromLabel(dates: List<String>): String {
    val distinct = dates.distinct()
    return if (distinct.size == 1) "Copied from " + LocalDate.parse(distinct.single())
        .format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)) else "Copied from multiple food days"
}

internal fun changeDraft(ids: List<String>, name: String?, draft: String): String {
    val prefix = if (ids.size == 1 && !name.isNullOrBlank()) "Change the $name: " else "Change "
    return prefix + draft + "\n\nSelected entry reference(s): " + ids.distinct().joinToString(", ")
}

/** Local synthetic tool call participates in the existing CL-08 result/replay contract. */
internal fun copyProposalBlocks(id: String, label: String, proposal: CopiedProposal): JsonArray =
    JsonArray(listOf(RequestPlan.text(label), buildJsonObject {
        put("type", "tool_use")
        put("id", "toolu_copy_" + id.replace("-", ""))
        put("name", RequestPlan.PROPOSAL_TOOL)
        put("input", buildJsonObject {
            put("replaces_open_proposal", false)
            put("items", JsonArray(proposal.foods.map { row ->
                buildJsonObject {
                    put("name", row.name); put("quantity", row.quantity); put("unit", row.unit)
                    put("meal_type", row.meal_type); put("kcal", row.kcal); put("protein_g", row.protein_g)
                    put("carbs_g", row.carbs_g); put("fat_g", row.fat_g)
                    put("fiber_g", row.fiber_g?.let(::JsonPrimitive) ?: JsonNull)
                    put("confidence", row.confidence); put("my_food_id", row.my_food_id?.let(::JsonPrimitive) ?: JsonNull)
                    put("food_date", row.date); put("eaten_at_local", JsonNull); put("replaces_entry_id", JsonNull)
                    put("brand", row.brand?.let(::JsonPrimitive) ?: JsonNull)
                    put("product_size", row.product_size?.let(::JsonPrimitive) ?: JsonNull)
                    put("note", row.note?.let(::JsonPrimitive) ?: JsonNull)
                    put("extra_nutrients", JsonArray(row.foodItem().nutrients.map { (key, value) ->
                        buildJsonObject { put("nutrient", key); put("amount", value) }
                    }))
                }
            }))
            put("drinks", JsonArray(proposal.drinks.map { row -> buildJsonObject {
                put("name", row.label); put("plain_water", row.plainWater); put("volume_ml", row.volumeMl)
                put("food_date", row.date)
                row.foodEntryId?.let { foodId -> put("food_item_index", proposal.foods.indexOfFirst { it.id == foodId }) }
            } }))
        })
    }))

internal fun ChatMessage.isCopiedReply(): Boolean = role == "assistant" && runCatching {
    Json.decodeFromString<JsonArray>(api_content).any { block ->
        block.jsonObject["type"]?.jsonPrimitive?.content == "tool_use" &&
            block.jsonObject["id"]?.jsonPrimitive?.content?.startsWith("toolu_copy_") == true
    }
}.getOrDefault(false)
