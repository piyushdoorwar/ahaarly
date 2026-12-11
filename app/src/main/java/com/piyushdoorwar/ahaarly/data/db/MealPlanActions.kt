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
    val today = digest.days.singleOrNull { it.date == digest.today }
    val stored = StoredMealPlan(id, chat, at, plan, targets, digest.todayEnergy, today?.completeTotal("protein_g"))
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

/** MP-24/27/50: one active plan per date; derive meal status from surviving food entries. */
internal data class MealPlanProjection(val actions: List<ChatActionRow> = emptyList(), val entries: List<FoodEntry> = emptyList()) {
    val plans get() = actions.mapNotNull { it.storedMealPlan() }
    fun active(date: String): StoredMealPlan? = actions.asSequence().filter { it.type == MEAL_PLAN && it.state == "shown" }
        .mapNotNull { it.storedMealPlan() }.filter { it.plan.foodDate == date && it.replacedBy == null }
        .maxWithOrNull(compareBy<StoredMealPlan> { it.createdAt }.thenBy { it.id })
    fun planningStarted(day: String): Boolean = actions.any { it.type == PLAN_NUDGE && it.payload == day }
    fun state(link: PlanMealLink): PlanMealState {
        val responses = actions.filter { it.mealLink(PLAN_MEAL_RESPONSE) == link }.map { it.message_id }.toSet()
        val rows = entries.filter { it.proposal_message_id in responses }
        return when {
            rows.any(FoodEntry::isLogged) -> PlanMealState.LOGGED
            rows.any { it.status == "proposed" } || actions.any {
                it.state == "pending" && it.mealLink(PLAN_MEAL_REQUEST) == link
            } -> PlanMealState.PENDING
            else -> PlanMealState.AVAILABLE
        }
    }
}

internal fun mealPlanToolResult(toolId: String, row: ChatActionRow?): JsonObject = buildJsonObject {
    put("type", "tool_result")
    put("tool_use_id", toolId)
    put("content", buildJsonObject {
        val plan = row?.storedMealPlan()
        put("status", if (plan == null) "unavailable" else if (row?.state == "replaced") "replaced" else "shown")
        if (plan != null) {
            put("plan_id", plan.id)
            put("food_date", requireNotNull(plan.plan.foodDate))
            plan.replacedBy?.let { put("replaced_by", it) }
        }
        put("logged", false)
    }.toString())
}
