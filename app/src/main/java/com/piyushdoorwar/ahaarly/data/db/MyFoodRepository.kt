package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.model.RecordIds
import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.ServingMeasure
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSave
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSaveState
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSaveResult
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class MyFoodRepository(private val database: AhaarlyDatabase) {
    private val dao = database.dayDao()
    val foods = dao.observeFoods().map { it.map(StoredFood::reference) }

    suspend fun snapshot() = dao.foods().map(StoredFood::reference)

    /** BK-20, BK-21: foods marked Needs review stay out of chat context and matching until fixed. */
    suspend fun usable() = snapshot().filter { it.food.issues().isEmpty() }

    suspend fun findByBarcode(code: String) = snapshot().firstOrNull { it.food.barcode == code }

    suspend fun save(food: MyFood, id: String? = null) = database.withTransaction {
        require(food.issues().isEmpty())
        val existing = food.barcode?.let { findByBarcode(it) }
        require(existing == null || existing.id == id) { "This barcode is already in My Foods." }
        // MF-19: the hydration attribute is not part of a shared product draft.
        if (id != null && snapshot().firstOrNull { it.id == id }?.food?.copy(counts_in_hydration = null) != food.copy(counts_in_hydration = null))
            database.myFoodCatalog().delete(id)
        dao.saveFood(StoredFood(id ?: RecordIds.new(), Json.encodeToString(food), System.currentTimeMillis()))
    }

    /** RSI-05: inspection is read-only. An existing record with a different payload
     * or a changed/removed edit target must never be overwritten by a stale review. */
    private suspend fun reviewedState(review: ReviewedFoodSave): ReviewedFoodSaveState {
        val current = snapshot().firstOrNull { it.id == review.recordId }?.food
        val action = review.sourceAction?.let { dao.action(it)?.state }
        if (current == review.food && (review.sourceAction == null || action == "confirmed"))
            return ReviewedFoodSaveState.SAVED
        if (review.sourceAction != null && action !in setOf("ready", "offered"))
            return ReviewedFoodSaveState.CONFLICT
        return if (current == review.original) ReviewedFoodSaveState.READY else ReviewedFoodSaveState.CONFLICT
    }

    internal suspend fun inspectReviewed(review: ReviewedFoodSave): ReviewedFoodSaveState =
        database.withTransaction { reviewedState(review) }

    internal suspend fun saveReviewed(review: ReviewedFoodSave): ReviewedFoodSaveResult = database.withTransaction {
        if (review.targetedEdit) {
            val original = review.original ?: return@withTransaction ReviewedFoodSaveResult.CONFLICT
            if (review.ownerId == null || review.sourceAction != null || review.sessionId != null ||
                review.catalogDraft != null || review.turnOffSharing || review.aiReviewEditBucket != null)
                return@withTransaction ReviewedFoodSaveResult.CONFLICT
            return@withTransaction when (editExisting(FoodReference(review.recordId, original), review.food)) {
                SavedFoodEditResult.COMMITTED -> ReviewedFoodSaveResult.COMMITTED
                SavedFoodEditResult.ALREADY_MATCHES -> ReviewedFoodSaveResult.RECONCILED
                SavedFoodEditResult.CONFLICT -> ReviewedFoodSaveResult.CONFLICT
            }
        }
        require(review.food.issues().isEmpty())
        when (reviewedState(review)) {
            ReviewedFoodSaveState.SAVED -> ReviewedFoodSaveResult.RECONCILED
            ReviewedFoodSaveState.CONFLICT -> ReviewedFoodSaveResult.CONFLICT
            ReviewedFoodSaveState.READY -> {
                review.sourceAction?.let { id ->
                    val state = dao.action(id)?.state
                    check(state in setOf("ready", "offered"))
                    check(dao.transitionAction(id, requireNotNull(state), "confirmed") == 1)
                }
                save(review.food, review.recordId)
                val draft = review.catalogDraft
                if (!review.turnOffSharing && draft != null && review.ownerId != null) {
                    check(draft.matchesSavedFood(review.food))
                    database.myFoodCatalog().put(MyFoodCatalogReceipt(review.recordId, review.operationId,
                        review.ownerId, Json.encodeToString(draft), System.currentTimeMillis()))
                }
                ReviewedFoodSaveResult.COMMITTED
            }
        }
    }

    suspend fun delete(id: String) = database.withTransaction {
        database.myFoodCatalog().delete(id)
        dao.deleteFood(id)
    }

    /** MF-22: deletes the food and returns what brings it back, its sharing receipt included. */
    internal suspend fun deleteForUndo(id: String): DeletedFood? = database.withTransaction {
        val row = dao.foods().firstOrNull { it.id == id } ?: return@withTransaction null
        val receipt = database.myFoodCatalog().get(id)
        delete(id)
        DeletedFood(row, receipt)
    }

    /** MF-22: the same row under the same ID. False when its barcode is on another food now. */
    internal suspend fun undoDelete(deleted: DeletedFood): Boolean = database.withTransaction {
        val barcode = deleted.row.reference().food.barcode
        if (dao.foods().any { it.id == deleted.row.id } || barcode != null && findByBarcode(barcode) != null)
            return@withTransaction false
        dao.saveFood(deleted.row)
        deleted.receipt?.let { database.myFoodCatalog().put(it) }
        true
    }

    /** MF-23: takes the barcode off and returns what puts it back. Null when the food changed meanwhile. */
    internal suspend fun removeBarcode(ref: FoodReference): DeletedFood? = database.withTransaction {
        val row = dao.foods().firstOrNull { it.id == ref.id } ?: return@withTransaction null
        val food = row.reference().food
        if (food != ref.food || food.barcode == null) return@withTransaction null
        val receipt = database.myFoodCatalog().get(ref.id)
        save(food.copy(barcode = null), ref.id)
        DeletedFood(row, receipt)
    }

    /** MF-23: only the barcode comes back; an edit made meanwhile stays. */
    internal suspend fun undoRemoveBarcode(removed: DeletedFood): Boolean = database.withTransaction {
        val before = removed.row.reference().food
        val code = before.barcode ?: return@withTransaction false
        val current = snapshot().firstOrNull { it.id == removed.row.id }?.food ?: return@withTransaction false
        if (current.barcode != null || findByBarcode(code) != null) return@withTransaction false
        save(current.copy(barcode = code), removed.row.id)
        if (current.copy(barcode = code) == before) removed.receipt?.let { database.myFoodCatalog().put(it) }
        true
    }

    internal suspend fun queueReviewedProduct(ref: FoodReference, owner: String,
        draft: com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission): Boolean = database.withTransaction {
        if (snapshot().firstOrNull { it.id == ref.id }?.food != ref.food || !draft.matchesSavedFood(ref.food))
            return@withTransaction false
        val old = database.myFoodCatalog().get(ref.id)
        if (old?.state in setOf("pending", "submitted", "already_listed") && old?.owner == owner)
            return@withTransaction false
        database.myFoodCatalog().put(MyFoodCatalogReceipt(ref.id, RecordIds.new(), owner,
            Json.encodeToString(draft), System.currentTimeMillis()))
        true
    }

    /** RSI-05: all three targeted edits compare the whole reviewed payload atomically.
     * An already-matching target is a no-op, not proof that a previous request committed. */
    private suspend fun editExisting(ref: FoodReference, desired: MyFood): SavedFoodEditResult {
        val current = snapshot().firstOrNull { it.id == ref.id } ?: return SavedFoodEditResult.CONFLICT
        if (desired.issues().isNotEmpty()) return SavedFoodEditResult.CONFLICT
        if (current.food == desired) return SavedFoodEditResult.ALREADY_MATCHES
        if (current.food != ref.food) return SavedFoodEditResult.CONFLICT
        val duplicate = desired.barcode?.let { findByBarcode(it) }
        if (duplicate != null && duplicate.id != ref.id) return SavedFoodEditResult.CONFLICT
        save(desired, ref.id)
        return SavedFoodEditResult.COMMITTED
    }

    internal suspend fun editFromCard(ref: FoodReference, edited: MyFood): SavedFoodEditResult = database.withTransaction {
        editExisting(ref, edited)
    }

    /** SC-19: attach only to the reviewed record; preserve every other field. */
    internal suspend fun attachBarcode(ref: FoodReference, code: String): SavedFoodEditResult = database.withTransaction {
        val attached = com.piyushdoorwar.ahaarly.core.barcode.BarcodeNudges.attach(ref.food, code, false)
            ?: return@withTransaction SavedFoodEditResult.CONFLICT
        editExisting(ref, attached)
    }

    internal suspend fun saveEquivalent(ref: FoodReference, edited: MyFood, measure: ServingMeasure): SavedFoodEditResult = database.withTransaction {
        val revised = ref.food.copy(equivalent_amount = edited.equivalent_amount, equivalent_unit = edited.equivalent_unit)
        if (!revised.supportsEquivalent(measure)) return@withTransaction SavedFoodEditResult.CONFLICT
        editExisting(ref, revised)
    }
}

internal enum class SavedFoodEditResult { COMMITTED, ALREADY_MATCHES, CONFLICT }

internal data class DeletedFood(val row: StoredFood, val receipt: MyFoodCatalogReceipt?) {
    val name get() = row.reference().food.name
}

private fun StoredFood.reference() = FoodReference(id, Json.decodeFromString<MyFood>(data))

fun FoodEntry.asMyFood() = MyFood(name, brand, product_size, portion = quantity, unit = unit, nutrients = foodItem().allValues())

/** DX-20: whether this estimate's food is already saved: by link, or by the same name, brand and size. */
internal fun FoodEntry.inMyFoods(saved: List<FoodReference>): Boolean {
    if (source == "my_food" || my_food_id != null && saved.any { it.id == my_food_id }) return true
    fun key(vararg parts: String?) = parts.map { com.piyushdoorwar.ahaarly.core.model.folded(it.orEmpty().trim()) }
    val mine = key(name, brand, product_size)
    return saved.any { key(it.food.name, it.food.brand, it.food.size) == mine }
}
