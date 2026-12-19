package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.chat.MealPlan
import com.piyushdoorwar.ahaarly.core.chat.WeekDigest
import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal const val MEAL_PLAN = "meal_plan"
internal const val PLAN_MEAL_REQUEST = "plan_meal_request"
internal const val PLAN_MEAL_RESPONSE = "plan_meal_response"
internal const val PLAN_NUDGE = "plan_nudge"

internal fun planNudgeAction(messageId: String, day: String, fromChip: Boolean) =
    ChatActionRow("plan-nudge:$messageId", messageId, PLAN_NUDGE, day, if (fromChip) "requested" else "shown")

@Serializable
internal data class StoredMealPlan(
    val id: String, val chatId: String, val createdAt: Long, val plan: MealPlan,
    val targets: DailyTargets, val loggedCalories: Double? = null, val loggedProtein: Double? = null,
    val replacedBy: String? = null,
) {
    val dayCalories: Double get() = plan.calories + (if (plan.scope == "rest_of_day") loggedCalories ?: 0.0 else 0.0)
    val dayProtein: Double? get() = if (plan.scope == "full_day") plan.protein else loggedProtein?.plus(plan.protein)
}

@Serializable
internal data class PlanMealLink(val planId: String, val mealIndex: Int)

internal fun storedPlanAction(id: String, chat: String, at: Long, plan: MealPlan,
    targets: DailyTargets, digest: WeekDigest): ChatActionRow {
    val stored = StoredMealPlan(id, chat, at, plan, targets, digest.todayEnergy, digest.todayProtein)
    return ChatActionRow(id, id, MEAL_PLAN, Json.encodeToString(stored), "shown")
}

internal fun ChatActionRow.storedMealPlan(): StoredMealPlan? =
    if (type == MEAL_PLAN) runCatching { Json.decodeFromString<StoredMealPlan>(payload) }
        .getOrNull()?.takeIf { it.id == id && it.plan.foodDate != null } else null

internal fun planMealRequestId(id: String) = "plan-request:$id"
internal fun planMealRequest(id: String, link: PlanMealLink) =
    ChatActionRow(planMealRequestId(id), id, PLAN_MEAL_REQUEST, Json.encodeToString(link), "pending")
internal fun planMealResponse(id: String, link: PlanMealLink) =
    ChatActionRow("plan-response:$id", id, PLAN_MEAL_RESPONSE, Json.encodeToString(link), "shown")
internal fun ChatActionRow.mealLink(kind: String): PlanMealLink? =
    if (type == kind) runCatching { Json.decodeFromString<PlanMealLink>(payload) }.getOrNull() else null

internal enum class PlanMealState { AVAILABLE, PENDING, LOGGED }

internal fun StoredMealPlan.matchesMeal(link: PlanMealLink, food: FoodEntry): Boolean =
    id == link.planId && plan.foodDate == food.date && plan.meals.getOrNull(link.mealIndex)?.slot == food.meal_type

/** MP-26a: check resolved rows, not free text. A linked review always contains new food. */
internal fun linkedMealProblem(plan: StoredMealPlan?, link: PlanMealLink,
    foods: List<FoodEntry>, drinks: List<DrinkEntry>): String? {
    val foodIds = foods.map { it.id }.toSet()
    return when {
        plan == null || plan.id != link.planId || plan.plan.meals.getOrNull(link.mealIndex) == null ->
            "the linked planned meal is no longer available"
        foods.isEmpty() -> "propose food for the selected planned meal, not only drinks"
        foods.any { !plan.matchesMeal(link, it) || it.edit_snapshot != null || it.status != "proposed" } ->
            "propose only new food entries for the selected plan meal and food day"
        drinks.any { it.date != plan.plan.foodDate || it.foodEntryId?.let { id -> id !in foodIds } == true } ->
            "include only same-day drinks; link them only to newly proposed food"
        else -> null
    }
}

/** MP-24/27/50: one active plan per date; derive meal status from surviving food entries. */
internal data class MealPlanProjection(val actions: List<ChatActionRow> = emptyList(), val entries: List<FoodEntry> = emptyList()) {
    val plans get() = actions.mapNotNull { it.storedMealPlan() }
    fun active(date: String): StoredMealPlan? = actions.asSequence().filter { it.type == MEAL_PLAN && it.state == "shown" }
        .mapNotNull { it.storedMealPlan() }.filter { it.plan.foodDate == date && it.replacedBy == null }
        .maxWithOrNull(compareBy<StoredMealPlan> { it.createdAt }.thenBy { it.id })
    fun canDiscard(planId: String, chat: String): Boolean {
        val plan = plans.firstOrNull { it.id == planId } ?: return false
        return plan.chatId == chat && active(plan.plan.foodDate.orEmpty())?.id == planId
    }
    fun discardedContext(chat: String, dates: Set<String>): List<String> =
        actions.filter { it.type == MEAL_PLAN && it.state == "discarded" }
            .mapNotNull { it.storedMealPlan() }
            .filter { it.chatId == chat && it.plan.foodDate in dates }
            .map { it.plan.foodDate.orEmpty() }.distinct().sorted().map { date ->
                "App meal-plan state for $date: a plan was discarded using the app control. " +
                    (if (active(date) == null) "No active plan remains." else "A different active plan exists.") +
                    " Discarding a plan does not change food already logged or separate open logging reviews."
            }

    fun planningStarted(day: String): Boolean = actions.any { it.type == PLAN_NUDGE && it.payload == day }
    fun state(link: PlanMealLink, excludingRequest: String? = null): PlanMealState {
        val plan = plans.firstOrNull { it.id == link.planId } ?: return PlanMealState.AVAILABLE
        if (plan.plan.meals.getOrNull(link.mealIndex) == null) return PlanMealState.AVAILABLE
        val responses = actions.filter { it.mealLink(PLAN_MEAL_RESPONSE) == link }.map { it.message_id }.toSet()
        val rows = entries.filter { it.proposal_message_id in responses }
        return when {
            rows.any { it.isLogged() && plan.matchesMeal(link, it) } -> PlanMealState.LOGGED
            rows.any { it.status == "proposed" } || actions.any {
                it.id != excludingRequest && it.state == "pending" && it.mealLink(PLAN_MEAL_REQUEST) == link
            } -> PlanMealState.PENDING
            else -> PlanMealState.AVAILABLE
        }
    }

    fun canStart(link: PlanMealLink, chat: String, day: String): Boolean {
        val plan = active(day) ?: return false
        return plan.id == link.planId && plan.chatId == chat && link.mealIndex in plan.plan.meals.indices &&
            state(link) == PlanMealState.AVAILABLE
    }

    fun canRetry(request: ChatActionRow, chat: String, day: String): Boolean {
        val link = request.mealLink(PLAN_MEAL_REQUEST) ?: return false
        val plan = active(day) ?: return false
        return request.state == "pending" && actions.any { it == request } &&
            plan.id == link.planId && plan.chatId == chat && link.mealIndex in plan.plan.meals.indices &&
            state(link, excludingRequest = request.id) == PlanMealState.AVAILABLE
    }
}

internal fun mealPlanToolResult(toolId: String, row: ChatActionRow?): JsonObject = buildJsonObject {
    put("type", "tool_result")
    put("tool_use_id", toolId)
    put("content", buildJsonObject {
        val plan = row?.storedMealPlan()
        put("status", if (plan == null) "unavailable" else when (row?.state) {
            "replaced" -> "replaced"
            "discarded" -> "discarded"
            else -> "shown"
        })
        if (plan != null) {
            put("plan_id", plan.id)
            put("food_date", requireNotNull(plan.plan.foodDate))
            plan.replacedBy?.let { put("replaced_by", it) }
        }
        put("logged", false)
    }.toString())
}

internal const val PLAN_SLOT_RESPONSE = "plan_slot_response"

/** MP-65: links the assistant message made by Add to today's log to one slot on one food day. */
internal fun planSlotKey(slot: String, date: String) = "$slot|$date"
internal fun planSlotLink(messageId: String, slot: String, date: String) =
    ChatActionRow("plan-slot:$messageId", messageId, PLAN_SLOT_RESPONSE, planSlotKey(slot, date), "shown")

/** MP-66: Review pending while an open proposal exists, Logged once confirmed entries survive. */
internal fun slotState(slot: String, date: String, links: List<ChatActionRow>, entries: List<FoodEntry>): PlanMealState {
    val messages = links.filter { it.type == PLAN_SLOT_RESPONSE && it.payload == planSlotKey(slot, date) }.map { it.message_id }.toSet()
    val rows = entries.filter { it.proposal_message_id in messages && it.meal_type == slot && it.date == date }
    return when {
        rows.any { it.isLogged() } -> PlanMealState.LOGGED
        rows.any { it.status == "proposed" } -> PlanMealState.PENDING
        else -> PlanMealState.AVAILABLE
    }
}
