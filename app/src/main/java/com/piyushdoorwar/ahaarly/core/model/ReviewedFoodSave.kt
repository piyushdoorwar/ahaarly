package com.piyushdoorwar.ahaarly.core.model

import kotlinx.serialization.Serializable

/** RSI-05 / MF-17: local-only snapshot of one explicitly reviewed save, not a new food proposal. */
@Serializable
internal data class ReviewedFoodSave(
    val operationId: String,
    val recordId: String,
    val food: MyFood,
    val original: MyFood? = null,
    val sourceAction: String? = null,
    val sessionId: String? = null,
    val ownerId: String? = null,
    val turnOffSharing: Boolean = false,
    val catalogDraft: com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission? = null,
    // OB-L2: null = no observed review edit; empty = changed, but kcal comparison unavailable.
    val aiReviewEditBucket: String? = null,
    val targetedEdit: Boolean = false,
)

internal enum class ReviewedFoodSaveState { READY, SAVED, CONFLICT }
internal enum class ReviewedFoodSaveResult { COMMITTED, RECONCILED, CONFLICT }
