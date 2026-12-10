package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** SK-04, SK-05: how a rejected call is answered and how many corrections a message gets. */
object SkillLimits {
    const val MAX_CORRECTIONS = 2

    /** Shared retry state: the last rejected call is answered with a stop instruction. */
    internal class CorrectionBudget {
        private var failures = 0
        private var stopSent = false
        internal data class Decision(val fail: Boolean, val escalate: Boolean = false, val stop: Boolean = false)
        fun reject(route: Route): Decision {
            if (stopSent) return Decision(fail = true)
            failures++
            val escalate = failures > MAX_CORRECTIONS && route.tier == ModelTier.FAST
            val allowed = MAX_CORRECTIONS + if (escalate || route.reason == RouteReason.ESCALATION) 1 else 0
            stopSent = failures > allowed
            return Decision(false, escalate, stopSent)
        }
    }

    /** Every rejected call receives an answer with its own tool ID (SK-04). */
    internal fun results(calls: List<JsonObject>, content: String, error: Boolean): JsonArray = JsonArray(calls.map { call ->
        buildJsonObject {
            put("type", "tool_result")
            put("tool_use_id", call.getValue("id").jsonPrimitive.content)
            put("content", content)
            if (error) put("is_error", true)
        }
    })

    /** The `is_error` tool result content: the reasons, and on the last one, the instruction to ask. */
    fun errorResult(errors: List<String>, stop: Boolean, issues: List<SkillIssue> = emptyList()): String = buildJsonObject {
        put("status", "rejected")
        put("errors", JsonArray(errors.map(::JsonPrimitive)))
        if (issues.isNotEmpty()) put("issues", kotlinx.serialization.json.Json.encodeToJsonElement(
            kotlinx.serialization.builtins.ListSerializer(SkillIssue.serializer()), issues))
        put(
            "next",
            if (stop) {
                "Do not call this tool again for this message. Ask the user one short question in your own words " +
                    "about what is missing; use ask_choice when the answer is one of a few known options."
            } else {
                "Nothing was shown or saved. Fix the named fields and call the tool again, or ask the user " +
                    "if the missing detail is theirs to give."
            },
        )
    }.toString()
}
