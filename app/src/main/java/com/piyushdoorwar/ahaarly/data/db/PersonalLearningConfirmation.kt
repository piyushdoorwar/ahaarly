package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import kotlinx.serialization.json.Json

internal const val AVOIDED_FOOD_CONFIRMING = "confirming_preference"
internal enum class PersonalLearningResult { CONFIRMED, UNAVAILABLE, REJECTED, UNCERTAIN }

/**
 * RSI-07 / MP-35: a model's proposed action is not consent. Only the explicit Add
 * handler invokes this function, and it must win the persisted action transition
 * before touching local preferences. No automatic replay after an interrupted write.
 */
internal suspend fun confirmPersonalLearning(
    row: ChatActionRow,
    transition: suspend (String, String) -> Boolean,
    persist: suspend (String) -> Boolean,
): PersonalLearningResult {
    if (row.type != "add_avoided_food" || row.state !in setOf("ready", "offered"))
        return PersonalLearningResult.UNAVAILABLE
    val name = runCatching { Json.decodeFromString<ActionDetails>(row.payload).text?.trim() }
        .getOrNull()?.takeIf { it.isNotBlank() && it.length <= 40 }
        ?: return PersonalLearningResult.UNAVAILABLE
    if (!transition(row.state, AVOIDED_FOOD_CONFIRMING)) return PersonalLearningResult.UNAVAILABLE
    // A failed/unknown write must not be automatically retried; a known rejection can
    // safely restore the offer. An exception leaves the claimed state for manual review.
    if (!persist(name)) {
        return if (transition(AVOIDED_FOOD_CONFIRMING, row.state)) PersonalLearningResult.REJECTED
        else PersonalLearningResult.UNCERTAIN
    }
    return if (transition(AVOIDED_FOOD_CONFIRMING, "confirmed")) PersonalLearningResult.CONFIRMED
    else PersonalLearningResult.UNCERTAIN
}
