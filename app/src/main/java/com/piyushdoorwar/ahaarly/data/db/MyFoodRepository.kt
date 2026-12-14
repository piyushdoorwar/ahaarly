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
        if (id != null && snapshot().firstOrNull { it.id == id }?.food != food)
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
                    check(draft.barcode == review.food.barcode)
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

    internal suspend fun queueReviewedProduct(ref: FoodReference, owner: String,
        draft: com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission): Boolean = database.withTransaction {
        if (snapshot().firstOrNull { it.id == ref.id }?.food != ref.food || ref.food.barcode != draft.barcode)
            return@withTransaction false
        val old = database.myFoodCatalog().get(ref.id)
        if (old?.state in setOf("pending", "submitted", "already_listed") && old?.owner == owner)
            return@withTransaction false
        database.myFoodCatalog().put(MyFoodCatalogReceipt(ref.id, RecordIds.new(), owner,
            Json.encodeToString(draft), System.currentTimeMillis()))
        true
    }

    suspend fun editFromCard(ref: FoodReference, edited: MyFood): Boolean = database.withTransaction {
        if (snapshot().firstOrNull { it.id == ref.id }?.food != ref.food) return@withTransaction false
        save(edited, ref.id)
        true
    }

    /** SC-19: attach only to the same current record; never replace nutrition with catalog data. */
    suspend fun attachBarcode(ref: FoodReference, code: String): Boolean = database.withTransaction {
        val current = snapshot().firstOrNull { it.id == ref.id } ?: return@withTransaction false
        if (current.food != ref.food) return@withTransaction false
        val attached = com.piyushdoorwar.ahaarly.core.barcode.BarcodeNudges.attach(
            current.food, code, findByBarcode(code) != null) ?: return@withTransaction false
        save(attached, current.id)
        true
    }

    suspend fun saveEquivalent(ref: FoodReference, edited: MyFood, measure: ServingMeasure): Boolean = database.withTransaction {
        val current = snapshot().firstOrNull { it.id == ref.id } ?: return@withTransaction false
        if (current.food != ref.food) return@withTransaction false
        val revised = current.food.copy(equivalent_amount = edited.equivalent_amount, equivalent_unit = edited.equivalent_unit)
        if (!revised.supportsEquivalent(measure)) return@withTransaction false
        save(revised, ref.id)
        true
    }
}

private fun StoredFood.reference() = FoodReference(id, Json.decodeFromString<MyFood>(data))

fun FoodEntry.asMyFood() = MyFood(name, brand, product_size, portion = quantity, unit = unit, nutrients = foodItem().allValues())
