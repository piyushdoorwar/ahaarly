package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource
import com.piyushdoorwar.ahaarly.data.db.FoodEntry

/** BC-05 / LK-19: one reviewed entry keeps its identity until a local commit succeeds. */
internal data class BarcodeReviewDraft(val entry: FoodEntry, val saveFood: MyFood?, val webResult: Boolean) {
    val needsWebConfirmation: Boolean
        get() = webResult && saveFood?.source == MyFoodSource.WEB_SEARCH

    fun edited(value: FoodEntry): BarcodeReviewDraft = copy(entry = value.copy(id = entry.id))

    fun afterLocalSave(committedId: String): BarcodeReviewDraft? =
        takeUnless { entry.id == committedId }
}
