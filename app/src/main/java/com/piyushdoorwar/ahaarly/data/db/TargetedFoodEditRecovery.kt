package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSave
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSaveResult
import com.piyushdoorwar.ahaarly.core.model.ReviewedFoodSaveState
import com.piyushdoorwar.ahaarly.core.model.ServingMeasure
import com.piyushdoorwar.ahaarly.core.barcode.BarcodeNudges
import com.piyushdoorwar.ahaarly.data.prefs.FoodSessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** RSI-05/MF-17/SC-19: reuse the existing local reviewed-save journal. Never
 * replay at startup, change sharing consent, or create catalog upload authority. */
internal class TargetedFoodEditRecovery(
    private val repository: MyFoodRepository,
    private val store: FoodSessionStore,
    private val owner: suspend () -> String?,
) {
    suspend fun card(ref: FoodReference, edited: MyFood) = submit(ref, edited)

    suspend fun barcode(ref: FoodReference, code: String): SavedFoodEditResult {
        val desired = BarcodeNudges.attach(ref.food, code, false) ?: return SavedFoodEditResult.CONFLICT
        return submit(ref, desired)
    }

    /** MF-23: the same protected edit for a food that already has a barcode. */
    suspend fun changeBarcode(ref: FoodReference, code: String): SavedFoodEditResult {
        val desired = BarcodeNudges.change(ref.food, code) ?: return SavedFoodEditResult.CONFLICT
        return submit(ref, desired)
    }

    suspend fun equivalent(ref: FoodReference, edited: MyFood, measure: ServingMeasure): SavedFoodEditResult {
        val desired = ref.food.copy(equivalent_amount = edited.equivalent_amount, equivalent_unit = edited.equivalent_unit)
        if (!desired.supportsEquivalent(measure)) return SavedFoodEditResult.CONFLICT
        return submit(ref, desired)
    }

    private suspend fun submit(ref: FoodReference, desired: MyFood): SavedFoodEditResult =
        FoodSessionStore.reviewedSaveMutex.withLock {
            val account = owner() ?: return@withLock SavedFoodEditResult.CONFLICT
            if (desired.issues().isNotEmpty()) return@withLock SavedFoodEditResult.CONFLICT
            val prior = withContext(Dispatchers.IO) { store.loadReviewedSave() }
            val review = if (prior != null) {
                if (!prior.targetedEdit || prior.ownerId != account || prior.recordId != ref.id ||
                    prior.original != ref.food || prior.food != desired) return@withLock SavedFoodEditResult.CONFLICT
                prior
            } else ReviewedFoodSave(RecordIds.new(), ref.id, desired, original = ref.food,
                ownerId = account, targetedEdit = true)
            if (prior == null) {
                when (repository.inspectReviewed(review)) {
                    ReviewedFoodSaveState.CONFLICT -> return@withLock SavedFoodEditResult.CONFLICT
                    ReviewedFoodSaveState.SAVED -> return@withLock SavedFoodEditResult.ALREADY_MATCHES
                    ReviewedFoodSaveState.READY -> Unit
                }
                // No Room write can begin before the exact reviewed payload is durable.
                withContext(Dispatchers.IO) { store.saveReviewedSave(review) }
            }
            if (owner() != account) return@withLock SavedFoodEditResult.CONFLICT
            val result = repository.saveReviewed(review)
            if (result == ReviewedFoodSaveResult.CONFLICT) return@withLock SavedFoodEditResult.CONFLICT
            try {
                withContext(Dispatchers.IO) { store.saveReviewedSave(null) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Food state is acknowledged. Retain the checkpoint for explicit cleanup.
            }
            if (result == ReviewedFoodSaveResult.COMMITTED) SavedFoodEditResult.COMMITTED
            else SavedFoodEditResult.ALREADY_MATCHES
        }
}
