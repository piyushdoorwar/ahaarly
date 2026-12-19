package com.piyushdoorwar.ahaarly.core.telemetry

/**
 * OB-06a: a fixed reason code for a failed Claude request. The API's message is read here,
 * on the device, only to pick a code; the message itself is never stored or sent (CL-15).
 */
object ClaudeErrorReason {
    const val GRAMMAR_TOO_LARGE = "grammar_too_large"
    const val PROMPT_TOO_LONG = "prompt_too_long"
    const val INVALID_TOOL_SCHEMA = "invalid_tool_schema"
    const val INVALID_REQUEST = "invalid_request"
    const val MODEL_NOT_FOUND = "model_not_found"
    const val AUTH = "auth"
    const val INSUFFICIENT_CREDITS = "insufficient_credits"
    const val DAILY_LIMIT = "daily_limit"
    const val AI_PAUSED = "ai_paused"
    const val AI_BLOCKED = "ai_blocked"
    const val TOO_MANY_REQUESTS = "too_many_requests"
    const val RATE_LIMITED = "rate_limited"
    const val OVERLOADED = "overloaded"
    const val SERVER_ERROR = "server_error"
    const val INTERRUPTED = "interrupted"
    const val NETWORK = "network"
    const val OTHER = "other"

    val all = setOf(
        GRAMMAR_TOO_LARGE, PROMPT_TOO_LONG, INVALID_TOOL_SCHEMA, INVALID_REQUEST, MODEL_NOT_FOUND, AUTH,
        INSUFFICIENT_CREDITS, DAILY_LIMIT, AI_PAUSED, AI_BLOCKED, TOO_MANY_REQUESTS,
        RATE_LIMITED, OVERLOADED, SERVER_ERROR, INTERRUPTED, NETWORK, OTHER,
    )

    /** OB-06a: the model tiers a failed request can report (MR-03). */
    val tiers = setOf("fast", "deep")

    /** Picks a reason from an API error response: its HTTP status, error type, and message. */
    fun of(status: Int?, type: String?, message: String?): String {
        val text = message.orEmpty().lowercase()
        return when {
            type == INSUFFICIENT_CREDITS -> INSUFFICIENT_CREDITS
            type == DAILY_LIMIT -> DAILY_LIMIT
            type == AI_PAUSED -> AI_PAUSED
            type == AI_BLOCKED -> AI_BLOCKED
            type == TOO_MANY_REQUESTS -> TOO_MANY_REQUESTS
            "grammar" in text && ("too large" in text || "too complex" in text) -> GRAMMAR_TOO_LARGE
            "prompt is too long" in text || "context window" in text || "too many tokens" in text -> PROMPT_TOO_LONG
            "schema" in text && "tool" in text -> INVALID_TOOL_SCHEMA
            status == 404 || type == "not_found_error" || ("model" in text && "not found" in text) -> MODEL_NOT_FOUND
            status == 401 || status == 403 || type == "authentication_error" || type == "permission_error" -> AUTH
            status == 429 || type == "rate_limit_error" || type == RATE_LIMITED -> RATE_LIMITED
            status == 529 || type == "overloaded_error" -> OVERLOADED
            (status != null && status in 500..599) || type == "api_error" -> SERVER_ERROR
            status == 400 || status == 409 || status == 413 || status == 422 || type == "invalid_request_error" ||
                type == "request_too_large" || type == "duplicate_request" -> INVALID_REQUEST
            else -> OTHER
        }
    }
}
