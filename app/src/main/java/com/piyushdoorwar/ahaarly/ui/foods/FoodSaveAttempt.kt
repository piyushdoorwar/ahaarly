package com.piyushdoorwar.ahaarly.ui.foods

import com.piyushdoorwar.ahaarly.core.storage.StorageSpace
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeMatch

/** LK-19: a failed local write leaves the submitted review intact and retryable. */
internal data class FoodSaveAttempt(
    val submitted: MyFood? = null,
    val saving: Boolean = false,
    val error: String? = null,
    val operationId: String = RecordIds.new(),
) {
    fun begin(food: MyFood): FoodSaveAttempt = copy(submitted = food, saving = true, error = null)

    fun failed(cause: Exception? = null): FoodSaveAttempt = copy(saving = false,
        error = StorageSpace.saveFailure(cause, "Couldn't save the food. Your changes are still here; try again."))

    fun returnedToReview(): FoodSaveAttempt = copy(saving = false, error = null)
}

/** SC-07: returning from web consent must preserve edits and the original lookup identity. */
internal fun reviewedWebMatch(match: BarcodeMatch, food: MyFood): BarcodeMatch = match.copy(food = food)
