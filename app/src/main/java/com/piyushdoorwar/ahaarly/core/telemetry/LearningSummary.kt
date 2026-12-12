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
) {
    fun sanitized(): LearningSummary? {
        if (skill !in skills || outcome !in outcomes || error !in errors) return null
        if (promptVersion.isNotEmpty() && !version.matches(promptVersion)) return null
        if (tier.isNotEmpty() && tier !in ClaudeErrorReason.tiers) return null
        if (attempts !in 0..32 || lookups !in 0..32 || corrections !in 0..32 || escalations !in 0..32 ||
            listOf(inputTokens, outputTokens, cacheWriteTokens, cacheReadTokens).any { it !in 0L..100_000_000L }) return null
        return this
    }

    companion object {
        val skills = setOf("unknown", "reply", "food_proposal", "meal_plan", "app_action", "choice")
        val outcomes = setOf("proposal_ready", "reply_ready", "unresolved", "invalid", "denied", "cancelled", "provider_failure", "local_failure")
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
    fun event(outcome: String, error: String = "", endNanos: Long = System.nanoTime()): TelemetryEvent =
        TelemetryEvent("learning", "turn_execution", screen = "day_chat",
            durationMs = ((endNanos - startNanos) / 1_000_000.0).coerceAtLeast(0.0),
            learning = LearningSummary(skill, outcome, promptVersion, tier, attempts, lookups, corrections, escalations,
                input, output, cacheWrite, cacheRead, error))
}
