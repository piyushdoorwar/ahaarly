package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.telemetry.ClaudeErrorReason

/** FR-04: persist only reason codes and derive safe copy on display. */
object ReplyFailure {
    const val MISSING_KEY = "missing_key"
    const val STOPPED = "stopped"
    const val REFUSED = "refused"
    const val CUT_OFF = "cut_off"
    const val LOOKUP_LIMIT = "lookup_limit"
    const val CORRECTION_LIMIT = "correction_limit"
    const val PLAN_MEAL_OBSOLETE = "plan_meal_obsolete"

    const val AMBIGUOUS_PRODUCT = "ambiguous_product"

    fun canRetry(reason: String?) = reason !in setOf(PLAN_MEAL_OBSOLETE, AMBIGUOUS_PRODUCT)

    fun needsKey(reason: String?) = reason == ClaudeErrorReason.AUTH || reason == MISSING_KEY

    /** CL-12: request problems and app failures also show the diagnosable detail line. */
    fun showsDetail(reason: String?) = reason in setOf(
        ClaudeErrorReason.GRAMMAR_TOO_LARGE, ClaudeErrorReason.PROMPT_TOO_LONG, ClaudeErrorReason.INVALID_TOOL_SCHEMA,
        ClaudeErrorReason.INVALID_REQUEST, ClaudeErrorReason.MODEL_NOT_FOUND, ClaudeErrorReason.OTHER,
    )

    fun fromStop(reason: String?): String = when (reason) {
        "refusal" -> REFUSED
        "max_tokens", "model_context_window_exceeded" -> CUT_OFF
        else -> ClaudeErrorReason.INTERRUPTED
    }

    fun message(reason: String?): String = when (reason) {
        ClaudeErrorReason.AUTH -> "Key rejected. Check your Anthropic API key in Settings."
        MISSING_KEY -> "Add an Anthropic API key in Settings, then retry."
        ClaudeErrorReason.RATE_LIMITED -> "Claude's rate limit was reached. Retry in a moment."
        ClaudeErrorReason.OVERLOADED, ClaudeErrorReason.SERVER_ERROR -> "Claude is busy. Retry in a moment."
        ClaudeErrorReason.NETWORK -> "Check your internet connection, then retry."
        ClaudeErrorReason.GRAMMAR_TOO_LARGE, ClaudeErrorReason.PROMPT_TOO_LONG,
        ClaudeErrorReason.INVALID_TOOL_SCHEMA, ClaudeErrorReason.INVALID_REQUEST, ClaudeErrorReason.MODEL_NOT_FOUND ->
            "An app problem prevented the reply. Diagnostics can report it. You can retry or discard this message."
        STOPPED -> "Stopped"
        null, ClaudeErrorReason.INTERRUPTED -> "The reply was interrupted. Try again."
        REFUSED -> "Claude couldn't help with that message."
        CUT_OFF -> "The reply was cut off. Try again."
        LOOKUP_LIMIT -> "Claude kept looking things up. Try again."
        CORRECTION_LIMIT -> "Claude couldn't complete that request. Try again."
        AMBIGUOUS_PRODUCT -> "The photos may describe different products or conflicting labels. Discard this request and send photos of one product at a time."
        PLAN_MEAL_OBSOLETE -> "This planned meal is no longer available to log. Discard this request or log what you ate in a new message."
        else -> "Couldn't complete the reply. Try again."
    }
}
