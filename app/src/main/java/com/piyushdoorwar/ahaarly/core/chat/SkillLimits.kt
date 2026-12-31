package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** RSI-04: stable categories from validator codes, never from free-form model or exception text. */
internal enum class RecoveryCategory {
    MISSING_INPUT, INVALID_INPUT, AMBIGUITY, TRANSIENT_FAILURE, UNAVAILABLE_CAPABILITY,
    UNCERTAIN_MUTATION, UNSAFE_ACTION, SUSPECTED_DEFECT, UNCLASSIFIED
}

internal fun recoveryCategory(code: String): RecoveryCategory = when (code) {
    "missing_volume", "missing_bottle_size", "missing_target", "missing_digest",
    "incomplete_equivalent", "missing_identity", "missing_portion", "missing_name",
    "missing_unit", "missing_nutrient", "missing_brand", "missing_size" -> RecoveryCategory.MISSING_INPUT
    "ambiguous_target", "ambiguous_product", "ambiguous_portion" -> RecoveryCategory.AMBIGUITY
    "multiple_calls", "invalid_input", "unknown_tool", "unknown_screen", "exclusive_volume",
    "invalid_fraction", "invalid_volume", "exclusive_link", "unknown_food_index", "unknown_food_id",
    "removed_value", "invalid_label", "wrong_planned_meal", "invalid_plan", "invalid_portion",
    "unknown_nutrient", "invalid_nutrient", "duplicate_nutrient" -> RecoveryCategory.INVALID_INPUT
    "transient_failure", "network_failure" -> RecoveryCategory.TRANSIENT_FAILURE
    "unavailable_capability", "label_photo_unavailable" -> RecoveryCategory.UNAVAILABLE_CAPABILITY
    "uncertain_mutation" -> RecoveryCategory.UNCERTAIN_MUTATION
    "unsafe_action", "definitive_denial", "duplicate_drink_link", "edited_food_link" -> RecoveryCategory.UNSAFE_ACTION
    "suspected_defect", "contract_defect" -> RecoveryCategory.SUSPECTED_DEFECT
    else -> RecoveryCategory.UNCLASSIFIED
}

/** SK-04, SK-05: how a rejected call is answered and how many corrections a message gets. */
object SkillLimits {
    const val MAX_CORRECTIONS = 2

    /** Shared retry state: the last rejected call is answered with a stop instruction. */
    internal class CorrectionBudget {
        private var failures = 0
        private var stopSent = false
        /** MR-05, MR-13: the second try is on the same model, so the message remembers that it had it. */
        private var escalated = false
        // Only turn-local, deterministic validation failures qualify. Never store these
        // arguments in diagnostics or persist them as learning evidence.
        private val rejectedInputs = mutableSetOf<List<JsonArray>>()
        internal data class Decision(val fail: Boolean, val escalate: Boolean = false, val stop: Boolean = false)
        fun reject(route: Route, calls: List<JsonObject> = emptyList(), issues: List<SkillIssue> = emptyList()): Decision {
            if (stopSent) return Decision(fail = true)
            failures++
            val blocked = issues.any { it.code in setOf("definitive_denial", "unsafe_action", "uncertain_mutation", "suspected_defect", "contract_defect") }
            // Some validators depend on current DB state, new evidence or assistant explanation.
            // Do not suppress a legitimate correction on those paths based on arguments alone.
            val deterministic = calls.isNotEmpty() && issues.isNotEmpty() && issues.all {
                it.code in setOf("multiple_calls", "unknown_tool", "invalid_input", "unknown_screen",
                    "exclusive_volume", "invalid_fraction", "exclusive_link", "missing_volume", "invalid_volume",
                    "incomplete_equivalent")
            }
            val repeated = deterministic && !rejectedInputs.add(calls.map {
                JsonArray(listOf(it["name"] ?: JsonNull, it["input"] ?: JsonNull))
            })
            if (blocked || repeated) {
                stopSent = true
                return Decision(fail = false, stop = true)
            }
            val escalate = failures > MAX_CORRECTIONS && !escalated && route.tier == ModelTier.FAST &&
                route.reason != RouteReason.ESCALATION
            if (escalate || route.reason == RouteReason.ESCALATION) escalated = true
            val allowed = MAX_CORRECTIONS + if (escalated) 1 else 0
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
        val categories = issues.map { recoveryCategory(it.code) }.distinct()
        if (categories.isNotEmpty()) put("recovery_categories", JsonArray(categories.map { JsonPrimitive(it.name.lowercase()) }))
        put(
            "next",
            if (RecoveryCategory.UNCERTAIN_MUTATION in categories) {
                "Do not repeat the write or claim that it succeeded or failed. Reconcile the existing receipt and current state before any retry; if unavailable, explain the uncertainty and offer explicit recovery."
            } else if (issues.any { it.code in setOf("definitive_denial", "unsafe_action", "suspected_defect", "contract_defect") }) {
                "Do not retry this operation or bypass the restriction. Explain the limitation and offer a safe alternative if one exists."
            } else if (stop) {
                "Do not call this tool again for this message. Ask the user one short question in your own words " +
                    "about what is missing; use ask_choice when the answer is one of a few known options. " +
                    "Keep known product, portion, label and target facts unchanged; do not invent missing evidence."
            } else {
                "Nothing was shown or saved. Fix the named fields and call the tool again, or ask the user " +
                    "if the missing detail is theirs to give. Preserve valid fields, verified label values and the intended target. " +
                    "Do not repeat an unchanged invalid request or invent missing evidence."
            },
        )
    }.toString()
}
