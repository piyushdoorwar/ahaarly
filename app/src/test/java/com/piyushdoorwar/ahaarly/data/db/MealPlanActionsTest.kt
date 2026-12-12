package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.chat.DigestFood
import com.piyushdoorwar.ahaarly.core.chat.MealPlan
import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import com.piyushdoorwar.ahaarly.core.chat.PlannedMeal
import com.piyushdoorwar.ahaarly.core.chat.weekDigest
import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class MealPlanActionsTest {
    private val today = LocalDate.parse("2026-12-11")
    private val target = DailyTargets(calories = 2000, protein = 100)
    private val meal = PlannedMeal("lunch", "Dal bowl", listOf(PlannedItem("Dal", "1 bowl",
        500.0, 20.0, 60.0, 12.0, 8.0, emptyList(), emptyList())))
    private val digest = weekDigest(today, listOf(DigestFood(today, "Breakfast",
        mapOf("kcal" to 1100.0, "protein_g" to 55.0))), { target }, false)
    private fun planRow(id: String, at: Long, date: String = today.toString()) =
        storedPlanAction(id, "chat", at, MealPlan(date, "rest_of_day", listOf(meal), ""), target, digest)
    private val entry = FoodEntry(id = "food", date = today.toString(), eaten_at = 1, eaten_at_offset = 0,
        meal_type = "lunch", name = "Dal", brand = null, quantity = 1.0, unit = "bowl",
        kcal = 500.0, protein_g = 20.0, carbs_g = 60.0, fat_g = 12.0, fiber_g = 8.0, nutrients = "{}",
        confidence = "medium", note = null, proposal_message_id = "answer", status = "proposed",
        created_at = 1, updated_at = 1)

    @Test fun MP_24_MP_50_latest_plan_by_food_date_and_replaced_history() {
        val old = planRow("old", 1)
        val new = planRow("new", 2)
        val tomorrow = planRow("tomorrow", 3, today.plusDays(1).toString())
        val replaced = old.copy(state = "replaced", payload = Json.encodeToString(requireNotNull(old.storedMealPlan()).copy(replacedBy = "new")))
        val projection = MealPlanProjection(listOf(replaced, new, tomorrow))
        assertEquals("new", projection.active(today.toString())?.id)
        assertEquals("tomorrow", projection.active(today.plusDays(1).toString())?.id)
        assertEquals("new", replaced.storedMealPlan()?.replacedBy)
        assertEquals(3, projection.plans.size)
    }

    @Test fun MP_24a_discarded_plan_is_historical_and_cannot_start_or_retry() {
        val old = planRow("old", 1).copy(state = "replaced")
        val shown = planRow("p", 2)
        val link = PlanMealLink("p", 0)
        val request = planMealRequest("user", link)
        val response = planMealResponse("answer", link)
        val active = MealPlanProjection(listOf(old, shown, request, response), listOf(entry.copy(status = "confirmed")))
        assertTrue(active.canDiscard("p", "chat"))
        assertFalse(active.canDiscard("p", "other-chat"))
        val discarded = shown.copy(state = "discarded")
        val projection = active.copy(actions = listOf(old, discarded, request, response))
        assertNull(projection.active(today.toString()))
        assertFalse(projection.canDiscard("p", "chat"))
        assertFalse(projection.canStart(link, "chat", today.toString()))
        assertFalse(projection.canRetry(request, "chat", today.toString()))
        assertEquals(PlanMealState.LOGGED, projection.state(link))
        assertTrue(projection.discardedContext("chat", setOf(today.toString())).single().contains("No active plan remains"))
        assertTrue(projection.discardedContext("other-chat", setOf(today.toString())).isEmpty())
        val content = Json.parseToJsonElement(mealPlanToolResult("tool", discarded)["content"]!!.jsonPrimitive.content).jsonObject
        assertEquals("discarded", content["status"]!!.jsonPrimitive.content)
        assertEquals("false", content["logged"]!!.jsonPrimitive.content)
    }

    @Test fun MP_23_MP_50_action_payload_round_trip_and_rest_of_day_totals() {
        val row = planRow("p", 1)
        val restored = Json.decodeFromString<ChatActionRow>(Json.encodeToString(row))
        val plan = requireNotNull(restored.storedMealPlan())
        assertEquals(1600.0, plan.dayCalories, 0.01)
        assertEquals(75.0, requireNotNull(plan.dayProtein), 0.01)
        assertEquals(target, plan.targets)
        assertEquals(row, restored)
    }

    @Test fun MP_10a_MP_50_partial_source_does_not_persist_complete_consumed_totals() {
        val partial = weekDigest(today, listOf(DigestFood(today, "Breakfast",
            mapOf("kcal" to 1100.0, "protein_g" to 55.0))), { target }, false, sourceComplete = false)
        val row = storedPlanAction("partial", "chat", 1L, MealPlan(today.toString(), "full_day", listOf(meal), ""), target, partial)
        val restored = requireNotNull(row.storedMealPlan())
        assertNull(restored.loggedCalories)
        assertNull(restored.loggedProtein)
        assertEquals(500.0, restored.dayCalories, 0.01)
    }

    @Test fun MP_26_MP_27_meal_status_follows_request_proposal_confirmation_and_deletion() {
        val link = PlanMealLink("p", 0)
        val request = planMealRequest("user", link)
        val response = planMealResponse("answer", link)
        val rows = listOf(planRow("p", 1), request.copy(state = "answered"), response)
        assertEquals(PlanMealState.PENDING, MealPlanProjection(listOf(planRow("p", 1), request)).state(link))
        assertEquals(PlanMealState.PENDING, MealPlanProjection(rows, listOf(entry)).state(link))
        assertEquals(PlanMealState.LOGGED, MealPlanProjection(rows, listOf(entry.copy(status = "confirmed"))).state(link))
        assertEquals(PlanMealState.LOGGED, MealPlanProjection(rows, listOf(entry.copy(status = "sync_failed"))).state(link))
        assertEquals(PlanMealState.AVAILABLE, MealPlanProjection(rows, emptyList()).state(link))
        assertEquals(PlanMealState.AVAILABLE, MealPlanProjection(rows, listOf(entry.copy(status = "pending_delete"))).state(link))
        assertEquals(PlanMealState.AVAILABLE, MealPlanProjection(rows, listOf(entry.copy(status = "confirmed"))).state(link.copy(mealIndex = 1)))
    }

    @Test fun MP_26a_retry_excludes_own_request_but_rejects_duplicate_or_obsolete_requests() {
        val link = PlanMealLink("p", 0)
        val request = planMealRequest("user", link)
        val plan = planRow("p", 1)
        val projection = MealPlanProjection(listOf(plan, request))
        assertFalse(projection.canStart(link, "chat", today.toString()))
        assertTrue(projection.canRetry(request, "chat", today.toString()))
        assertFalse(projection.canRetry(request, "other-chat", today.toString()))
        assertFalse(projection.canRetry(request, "chat", today.plusDays(1).toString()))
        assertFalse(projection.copy(actions = listOf(plan, request.copy(state = "obsolete")))
            .canRetry(request, "chat", today.toString()))
        assertFalse(projection.copy(actions = projection.actions + planMealRequest("duplicate", link))
            .canRetry(request, "chat", today.toString()))
        assertFalse(projection.copy(actions = projection.actions + planRow("new", 2))
            .canRetry(request, "chat", today.toString()))
        assertFalse(projection.copy(actions = projection.actions + planMealResponse("answer", link),
            entries = listOf(entry.copy(status = "confirmed"))).canRetry(request, "chat", today.toString()))
    }

    @Test fun MP_26a_new_log_requires_active_today_plan_and_available_meal() {
        val plan = planRow("p", 1)
        val link = PlanMealLink("p", 0)
        val projection = MealPlanProjection(listOf(plan))
        assertTrue(projection.canStart(link, "chat", today.toString()))
        assertFalse(projection.canStart(link.copy(mealIndex = -1), "chat", today.toString()))
        assertFalse(projection.canStart(link.copy(mealIndex = 1), "chat", today.toString()))
        assertFalse(projection.canStart(link, "chat", today.plusDays(1).toString()))
        assertFalse(projection.canStart(link, "other", today.toString()))
        assertFalse(projection.copy(actions = listOf(plan.copy(state = "replaced"))).canStart(link, "chat", today.toString()))
    }

    @Test fun MP_26a_linked_proposal_requires_food_in_selected_day_slot_and_only_new_drink_links() {
        val link = PlanMealLink("p", 0)
        val plan = requireNotNull(planRow("p", 1).storedMealPlan())
        val drink = DrinkEntry("drink", today.toString(), 1, 0, "Water", true, 250.0,
            null, "answer", DRINK_PROPOSED)
        assertNull(linkedMealProblem(plan, link, listOf(entry), emptyList()))
        assertNull(linkedMealProblem(plan, link, listOf(entry), listOf(drink)))
        assertNull(linkedMealProblem(plan, link, listOf(entry), listOf(drink.copy(foodEntryId = entry.id))))
        assertNotNull(linkedMealProblem(plan, link, emptyList(), listOf(drink)))
        assertNotNull(linkedMealProblem(plan, link, listOf(entry.copy(date = today.minusDays(1).toString())), emptyList()))
        assertNotNull(linkedMealProblem(plan, link, listOf(entry.copy(meal_type = "dinner")), emptyList()))
        assertNotNull(linkedMealProblem(plan, link, listOf(entry.copy(edit_snapshot = "{}")), emptyList()))
        assertNotNull(linkedMealProblem(plan, link, listOf(entry.copy(status = "confirmed")), emptyList()))
        assertNotNull(linkedMealProblem(plan, link, listOf(entry), listOf(drink.copy(foodEntryId = "old-food"))))
        assertNotNull(linkedMealProblem(plan, link, listOf(entry), listOf(drink.copy(date = today.plusDays(1).toString()))))
        assertNotNull(linkedMealProblem(null, link, listOf(entry), emptyList()))
    }

    @Test fun MP_27a_moving_or_deleting_last_matching_food_clears_logged() {
        val link = PlanMealLink("p", 0)
        val actions = listOf(planRow("p", 1), planMealResponse("answer", link))
        val saved = entry.copy(status = "confirmed")
        val another = saved.copy(id = "another")
        val moved = saved.copy(meal_type = "dinner")
        assertEquals(PlanMealState.LOGGED, MealPlanProjection(actions, listOf(moved, another)).state(link))
        assertEquals(PlanMealState.AVAILABLE, MealPlanProjection(actions, listOf(moved)).state(link))
        assertEquals(PlanMealState.AVAILABLE, MealPlanProjection(actions, listOf(saved.copy(date = today.plusDays(1).toString()))).state(link))
        assertEquals(PlanMealState.AVAILABLE, MealPlanProjection(actions, listOf(saved.copy(status = "pending_delete"))).state(link))
    }

    @Test fun MP_27a_restored_replacement_keeps_link_and_obsolete_requests_do_not_block() {
        val link = PlanMealLink("p", 0)
        val actions = listOf(planRow("p", 1), planMealRequest("user", link).copy(state = "obsolete"),
            planMealResponse("answer", link), planMealResponse("correction", link))
        val restored = Json.decodeFromString<List<ChatActionRow>>(Json.encodeToString(actions))
        // DAO excludes resolved proposed rows; confirmed history survives.
        val corrected = entry.copy(id = "corrected", proposal_message_id = "correction")
        assertEquals(PlanMealState.PENDING, MealPlanProjection(restored, listOf(corrected)).state(link))
        assertEquals(PlanMealState.LOGGED, MealPlanProjection(restored, listOf(corrected.copy(status = "confirmed"))).state(link))
        assertEquals(PlanMealState.AVAILABLE, MealPlanProjection(restored).state(link))
        assertTrue(MealPlanProjection(restored).canStart(link, "chat", today.toString()))
    }

    @Test fun MP_27a_orphan_link_cannot_create_meal_state() {
        val link = PlanMealLink("missing", 0)
        val projection = MealPlanProjection(listOf(planMealRequest("user", link),
            planMealResponse("answer", link)), listOf(entry.copy(status = "confirmed")))
        assertEquals(PlanMealState.AVAILABLE, projection.state(link))
        assertFalse(projection.canStart(link, "chat", today.toString()))
    }

    @Test fun MP_38_MP_40_active_plan_today_and_started_request_are_independent_of_other_dates() {
        val tomorrow = planRow("tomorrow", 3, today.plusDays(1).toString())
        val request = planNudgeAction("user", today.toString(), true)
        val projection = MealPlanProjection(listOf(tomorrow, request))
        assertNull(projection.active(today.toString()))
        assertTrue(projection.planningStarted(today.toString()))
        assertFalse(projection.planningStarted(today.plusDays(1).toString()))
        assertEquals("requested", request.state)
        assertEquals("shown", planNudgeAction("manual", today.toString(), false).state)
    }

    @Test fun MP_25_terminal_result_is_not_a_log_and_digest_is_redacted_in_replay() {
        val result = mealPlanToolResult("toolu_plan", planRow("p", 1))
        assertEquals("toolu_plan", result.getValue("tool_use_id").jsonPrimitive.content)
        val content = Json.parseToJsonElement(result.getValue("content").jsonPrimitive.content).jsonObject
        assertEquals("shown", content.getValue("status").jsonPrimitive.content)
        assertEquals("false", content.getValue("logged").jsonPrimitive.content)
        val call = Json.decodeFromString<JsonArray>("""[{"type":"tool_use","name":"get_week_digest","id":"digest"}]""")
        val history = Json.decodeFromString<JsonArray>("""[{"type":"tool_result","tool_use_id":"digest","content":"private history"}]""")
        val replay = Lookups.redactHealthResultsForReplay(listOf(call, history))
        assertFalse(replay[1].toString().contains("private history"))
        assertEquals(call, replay[0])
    }
}
