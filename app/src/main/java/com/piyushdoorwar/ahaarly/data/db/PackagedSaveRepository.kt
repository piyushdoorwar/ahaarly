package com.piyushdoorwar.ahaarly.data.db

import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.core.barcode.PackagedMatchKind
import com.piyushdoorwar.ahaarly.core.barcode.PackagedSave
import com.piyushdoorwar.ahaarly.core.barcode.match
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
        if (row.status != "proposed" || food.issues().isNotEmpty() || food.brand.isNullOrBlank() ||
            food.size.isNullOrBlank()) return@withTransaction false
        val marker = dao.action(packagedSaveId(entryId)) ?: return@withTransaction false
        val original = marker.packagedSave() ?: return@withTransaction false
        if (food.barcode != original.food.barcode) return@withTransaction false
        val updated = PackagedSave(food.afterManualEdit(original.food), emptyList())
        dao.updateActionPayload(marker.id, "ready", Json.encodeToString(updated)) == 1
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
