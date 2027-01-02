package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.telemetry.ClaudeErrorReason

/** FR-04: persist only reason codes and derive safe copy on display. */
object ReplyFailure {
    const val STOPPED = "stopped"
    const val REFUSED = "refused"
    const val CUT_OFF = "cut_off"
    const val LOOKUP_LIMIT = "lookup_limit"
    const val CORRECTION_LIMIT = "correction_limit"
    const val PLAN_MEAL_OBSOLETE = "plan_meal_obsolete"

    const val AMBIGUOUS_PRODUCT = "ambiguous_product"

    /** FU-11: every entry attached to the message has left the log. */
    const val ENTRY_GONE = "entry_gone"

    fun canRetry(reason: String?) = reason !in setOf(PLAN_MEAL_OBSOLETE, AMBIGUOUS_PRODUCT, ENTRY_GONE)

    fun needsCredits(reason: String?) = reason == ClaudeErrorReason.INSUFFICIENT_CREDITS

    /** LT-16: credits, the daily limit and a paused or blocked account, which have their own messages. */
    fun isHostedLimit(reason: String?) = needsCredits(reason) || reason in setOf(
        ClaudeErrorReason.DAILY_LIMIT, ClaudeErrorReason.AI_PAUSED, ClaudeErrorReason.AI_BLOCKED,
    )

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
        ClaudeErrorReason.AUTH -> "Your sign-in has expired. Sign in again, then retry."
        ClaudeErrorReason.INSUFFICIENT_CREDITS -> "Not enough credits. Redeem a voucher to continue."
        ClaudeErrorReason.DAILY_LIMIT -> "Daily AI limit reached. It resets at midnight."
        ClaudeErrorReason.AI_PAUSED -> "AI is paused right now. Logging without AI still works."
        ClaudeErrorReason.AI_BLOCKED -> "AI is not available for this account."
        ClaudeErrorReason.TOO_MANY_REQUESTS -> "Too many AI requests are running. Try again shortly."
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
        ENTRY_GONE -> ChangeReply.goneOnRetry(null)
        PLAN_MEAL_OBSOLETE -> "This planned meal is no longer available to log. Discard this request or log what you ate in a new message."
        else -> "Couldn't complete the reply. Try again."
    }
}
