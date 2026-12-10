package com.piyushdoorwar.ahaarly.data.db

/** CF-14: display once per card or review, not for manual, saved-food or catalog values.
 * A standalone chat drink is a Claude proposal today; future local quick entries
 * must supply their non-AI origin when QE-05 is implemented.
 */
internal fun needsEstimateNotice(
    foods: List<FoodEntry>, drinks: List<DrinkEntry> = emptyList(),
): Boolean = foods.any { it.source == "claude" } ||
    drinks.any { it.proposalMessageId != null && it.foodEntryId == null }
