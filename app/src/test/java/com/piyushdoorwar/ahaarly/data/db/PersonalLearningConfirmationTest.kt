package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PersonalLearningConfirmationTest {
    private fun offer(state: String = "ready", name: String = "okra", type: String = "add_avoided_food") =
        ChatActionRow("offer", "reply", type, Json.encodeToString(ActionDetails("Add to foods you avoid?", text = name)), state)

    @Test fun RSI_07_MP_35_explicit_claim_preserves_other_profile_facts_and_consumes_offer_once() = runBlocking {
        val initial = AboutMe(goal = "maintain", foodPreferences = FoodPreferences(
            allergies = setOf("peanuts"), diet = "vegetarian", focus = setOf("high_protein"), country = "IN"))
        var profile = initial
        var state = "ready"
        var writes = 0
        suspend fun confirm(row: ChatActionRow) = confirmPersonalLearning(row,
            transition = { previous, next -> if (state == previous) { state = next; true } else false },
            persist = { name ->
                writes++
                profile = profile.copy(foodPreferences = profile.foodPreferences.withAvoidedFood(name))
                true
            })
        assertEquals(initial, profile)
        assertEquals(PersonalLearningResult.CONFIRMED, confirm(offer()))
        assertEquals(initial.copy(foodPreferences = initial.foodPreferences.copy(avoidedFoods = listOf("okra"))), profile)
        assertEquals("confirmed", state)
        assertEquals(PersonalLearningResult.UNAVAILABLE, confirm(offer()))
        assertEquals(1, writes)
    }

    @Test fun RSI_07_dismissed_stale_invalid_and_other_actions_cannot_write() = runBlocking {
        for (row in listOf(offer("dismissed"), offer("confirmed"), offer(AVOIDED_FOOD_CONFIRMING),
            offer(name = ""), offer(name = "x".repeat(41)), offer(type = "change_allergy"),
            offer().copy(payload = "invalid"))) {
            assertEquals(PersonalLearningResult.UNAVAILABLE,
                confirmPersonalLearning(row, { _, _ -> error("must not claim") }, { error("must not write") }))
        }
        assertEquals(PersonalLearningResult.UNAVAILABLE,
            confirmPersonalLearning(offer(), { _, _ -> false }, { error("dismissal won") }))
    }

    @Test fun RSI_07_known_rejection_restores_offer_and_uncertain_write_never_replays() = runBlocking {
        var state = "offered"
        val transition: suspend (String, String) -> Boolean = { previous, next ->
            if (state == previous) { state = next; true } else false
        }
        assertEquals(PersonalLearningResult.REJECTED, confirmPersonalLearning(offer("offered"), transition, { false }))
        assertEquals("offered", state)
        try {
            confirmPersonalLearning(offer("offered"), transition, { throw IllegalStateException("interrupted") })
            fail("expected interruption")
        } catch (_: IllegalStateException) { }
        assertEquals(AVOIDED_FOOD_CONFIRMING, state)
        assertEquals(PersonalLearningResult.UNAVAILABLE,
            confirmPersonalLearning(offer("offered"), transition, { error("must not replay") }))
    }
}
