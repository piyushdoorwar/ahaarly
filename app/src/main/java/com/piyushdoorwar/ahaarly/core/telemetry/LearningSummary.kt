package com.piyushdoorwar.ahaarly.core.telemetry

import kotlinx.serialization.Serializable

/** RSI-01..03: one bounded summary per execution, never a prompt, ID or tool argument. */
@Serializable
data class LearningSummary(
    val skill: String = "unknown",
    val outcome: String = "unresolved",
    val promptVersion: String = "",
    val tier: String = "",
    val attempts: Int = 0,
    val lookups: Int = 0,
    val corrections: Int = 0,
    val escalations: Int = 0,
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    val cacheWriteTokens: Long = 0,
    val cacheReadTokens: Long = 0,
    val error: String = "",
    val retry: Boolean = false,
    val modelVersion: String = "",
    val knownCostMicros: Long = 0,
    val pricedCalls: Int = 0,
    val unknownCostCalls: Int = 0,
    val syncPending: Boolean = false,
) {
    fun sanitized(): LearningSummary? {
        if (skill !in skills || outcome !in outcomes || error !in errors) return null
        if (promptVersion.isNotEmpty() && !version.matches(promptVersion)) return null
        if (tier.isNotEmpty() && tier !in ClaudeErrorReason.tiers) return null
        if (attempts !in 0..32 || lookups !in 0..32 || corrections !in 0..32 || escalations !in 0..32 ||
            listOf(inputTokens, outputTokens, cacheWriteTokens, cacheReadTokens).any { it !in 0L..100_000_000L }) return null
        if (modelVersion !in models || knownCostMicros !in 0L..1_000_000_000L || pricedCalls !in 0..32 || unknownCostCalls !in 0..32) return null
        return this
    }

    companion object {
        val skills = setOf("unknown", "reply", "food_proposal", "meal_plan", "app_action", "choice")
        val outcomes = setOf("proposal_ready", "reply_ready", "unresolved", "invalid", "denied", "cancelled", "provider_failure", "local_failure", "confirmed", "user_edited", "discarded")
        val models = setOf("", "unknown", "mixed", "claude-haiku-5-5", "claude-haiku-4-5", "claude-haiku-4-5-20251001", "claude-sonnet-4-5", "claude-sonnet-4-5-20250929", "claude-sonnet-4-6", "claude-sonnet-5", "claude-sonnet-5-5")
        fun model(value: String?): String = value?.takeIf { it in models && it !in setOf("", "mixed", "unknown") } ?: "unknown"
        val errors = setOf("", "correction_limit", "lookup_limit", "plan_meal_obsolete", "refused", "cut_off", "stopped",
            "local_failure") + ClaudeErrorReason.all
        private val version = Regex("20[0-9]{2}-[0-9]{2}-[0-9]{2}\\.[0-9]{1,3}")
    }
}

/** Mutable, turn-local only; no persistent ID, content, model label, or user data. */
internal class LearningExecution(private val startNanos: Long = System.nanoTime()) {
    var skill = "unknown"
    var attempts = 0
    var lookups = 0
    var corrections = 0
    var escalations = 0
    var tier = ""
    var promptVersion = ""
    var input = 0L
    var output = 0L
    var cacheWrite = 0L
    var cacheRead = 0L
    var retry = false
    private var modelVersion = ""
    private var knownCost = java.math.BigDecimal.ZERO
    private var priced = 0
    private var unknown = 0
    fun recordCost(model: String, input: Long, output: Long, cacheWrite: Long, cacheRead: Long) {
        val safeModel = LearningSummary.model(model)
        modelVersion = if (modelVersion.isEmpty() || modelVersion == safeModel) safeModel else "mixed"
        val cost = com.piyushdoorwar.ahaarly.core.usage.UsagePricing.cost(
            com.piyushdoorwar.ahaarly.core.usage.UsageCall(0, "chat", model, input, output, cacheWrite, cacheRead))
        if (cost == null) unknown++ else { priced++; knownCost += cost }
    }
    fun event(outcome: String, error: String = "", endNanos: Long = System.nanoTime()): TelemetryEvent =
        TelemetryEvent("learning", "turn_execution", screen = "day_chat",
            durationMs = ((endNanos - startNanos) / 1_000_000.0).coerceAtLeast(0.0),
            learning = LearningSummary(skill, outcome, promptVersion, tier, attempts, lookups, corrections, escalations,
                input, output, cacheWrite, cacheRead, error, retry, modelVersion,
                knownCost.movePointRight(6).setScale(0, java.math.RoundingMode.HALF_UP).toLong(),
                priced, unknown + (attempts - priced - unknown).coerceAtLeast(0)))
}
