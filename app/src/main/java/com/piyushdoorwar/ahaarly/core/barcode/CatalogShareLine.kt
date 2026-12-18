package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodSource

/** PK-17b: the saved-food catalog receipt states in plain words. */
internal fun myFoodCatalogStatus(state: String): String = when (state) {
    "pending" -> "Sending to Ahaarly"
    "submitted" -> "Shared with Ahaarly"
    "already_listed" -> "Already in the Ahaarly catalog"
    "not_shared" -> "Not shared: sharing is off or you're signed out"
    "quota" -> "Daily sharing limit reached, it retries later"
    "invalid" -> "Not shared: the catalog couldn't accept these values"
    else -> "Not sent yet"
}

/** PK-17b: one short status and at most one small action for a saved food with a barcode. */
internal data class CatalogLine(val text: String, val action: String?)

internal fun savedCatalogLine(food: MyFood, state: String?, eligible: Boolean): CatalogLine = when {
    state != null -> CatalogLine(myFoodCatalogStatus(state),
        "Try again".takeIf { eligible && state !in setOf("pending", "submitted", "already_listed", "not_shared", "quota", "invalid") })
    eligible -> CatalogLine("Not sent yet", "Send now")
    food.source != MyFoodSource.LABEL_PHOTO -> CatalogLine("Not shared: typed or estimated nutrition", null)
    else -> CatalogLine("Not shared: needs energy, protein, carbs and fat", null)
}
