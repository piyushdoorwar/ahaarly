package com.piyushdoorwar.ahaarly.data.db

import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.core.barcode.PackagedMatchKind
import com.piyushdoorwar.ahaarly.core.barcode.PackagedSave
import com.piyushdoorwar.ahaarly.core.barcode.match
import com.piyushdoorwar.ahaarly.core.barcode.afterReview
import com.piyushdoorwar.ahaarly.core.barcode.withDetails
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import kotlinx.serialization.json.Json

internal const val PACKAGED_SAVE = "packaged_save"
internal fun packagedSaveId(entryId: String) = "packaged:$entryId"
internal fun packagedSaveAction(entryId: String, messageId: String, capture: PackagedSave) =
    ChatActionRow(packagedSaveId(entryId), messageId, PACKAGED_SAVE, Json.encodeToString(capture))
internal fun ChatActionRow.packagedSave(): PackagedSave? =
    if (type == PACKAGED_SAVE) runCatching { Json.decodeFromString<PackagedSave>(payload) }.getOrNull() else null

/** PK-07..09: all changes in approve run inside DrinkRepository.approveWithFood's transaction. */
internal class PackagedSaveRepository(private val database: AhaarlyDatabase) {
    private val dao = database.dayDao()
    private val foods = MyFoodRepository(database)

    suspend fun skip(entryId: String) {
        dao.transitionAction(packagedSaveId(entryId), "ready", "skipped")
    }

    suspend fun details(entryId: String, food: MyFood): Boolean = database.withTransaction {
        val row = dao.entry(entryId) ?: return@withTransaction false
        if (row.status != "proposed" && !row.isLogged()) return@withTransaction false
        if (row.status == "proposed" && row.proposal_message_id?.let { dao.message(it)?.proposal_resolution } != null)
            return@withTransaction false
        val marker = dao.action(packagedSaveId(entryId)) ?: return@withTransaction false
        if (marker.state != "ready") return@withTransaction false
        val original = marker.packagedSave() ?: return@withTransaction false
        if (original.food.barcode != null && food.barcode != original.food.barcode) return@withTransaction false
        // A changed weight/volume reference also changes the implied label nutrition.
        val revised = if (food.equivalent_amount != original.food.equivalent_amount ||
            food.equivalent_unit != original.food.equivalent_unit) food.copy(source = MyFoodSource.MANUAL, sourceUrl = null)
            else food
        val updated = original.withDetails(revised).let { capture ->
            if (revised.source == MyFoodSource.MANUAL) capture.copy(food = capture.food.copy(source = MyFoodSource.MANUAL, sourceUrl = null))
            else capture
        }
        if (!updated.complete) return@withTransaction false
        if (dao.updateActionPayload(marker.id, "ready", Json.encodeToString(updated)) != 1) return@withTransaction false
        // PK-10: a receipt can complete the library save after the food has been logged.
        // Reuse the same deduplication, never re-log the entry or touch Health Connect.
        if (row.isLogged()) {
            val linked = approve(row)
            if (linked.my_food_id != row.my_food_id) dao.updateEntries(listOf(linked))
        }
        true
    }

    /** PK-11: called within the transaction that updates the proposed food. */
    suspend fun editReview(before: FoodEntry, after: FoodEntry, changedNutrients: Set<String>) {
        val marker = dao.action(packagedSaveId(before.id)) ?: return
        if (marker.state != "ready") return
        val original = marker.packagedSave() ?: return
        val changedIdentity = buildSet {
            if (before.name != after.name) add("name")
            if (before.brand != after.brand) add("brand")
            if (before.product_size != after.product_size) add("pack_size")
        }
        val updated = original.afterReview(after.name, after.brand, after.product_size, changedIdentity,
            after.quantity, after.unit, after.foodItem().allValues(), changedNutrients)
        if (updated != original) check(dao.updateActionPayload(marker.id, "ready", Json.encodeToString(updated)) == 1)
    }

    suspend fun approve(row: FoodEntry): FoodEntry {
        val marker = dao.action(packagedSaveId(row.id)) ?: return row
        if (marker.state != "ready") return row
        val capture = marker.packagedSave() ?: return row
        if (!capture.complete) return row
        val match = capture.match(foods.snapshot())
        val (id, state) = when (match.kind) {
            PackagedMatchKind.NEW -> {
                val id = RecordIds.new()
                foods.save(capture.food, id)
                id to "created"
            }
            PackagedMatchKind.MATCH -> {
                val existing = requireNotNull(match.existing)
                if (match.attachBarcode) foods.save(existing.food.copy(barcode = capture.food.barcode), existing.id)
                existing.id to "matched"
            }
            PackagedMatchKind.DIFFERENT -> requireNotNull(match.existing).id to "different"
            PackagedMatchKind.AMBIGUOUS -> {
                check(dao.transitionAction(marker.id, "ready", "ambiguous") == 1)
                return row
            }
        }
        check(dao.transitionAction(marker.id, "ready", state) == 1)
        return row.copy(my_food_id = id)
    }

    /** Undo only this library save; never alter logged nutrition, timestamps, or Health Connect. */
    suspend fun undo(entryId: String) = database.withTransaction {
        val marker = dao.action(packagedSaveId(entryId)) ?: return@withTransaction
        if (marker.state != "created") return@withTransaction
        val capture = marker.packagedSave() ?: return@withTransaction
        val entry = dao.entry(entryId)?.takeIf(FoodEntry::isLogged) ?: return@withTransaction
        val id = entry.my_food_id ?: return@withTransaction
        val saved = foods.snapshot().firstOrNull { it.id == id }
        if (saved?.food == capture.food && dao.otherFoodLinks(id, entryId) == 0) foods.delete(id)
        dao.updateEntries(listOf(entry.copy(my_food_id = null)))
        check(dao.transitionAction(marker.id, "created", "undone") == 1)
    }
}
