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
    val costMatched: Boolean = false,
    val validationFailures: Int = 0,
    // Review-only observed execution chain; zero means no chain information.
    val taskExecutions: Int = 0,
    val taskComplete: Boolean = false,
) {
    fun sanitized(): LearningSummary? {
        if (skill !in skills || outcome !in outcomes || error !in errors) return null
        if (promptVersion.isNotEmpty() && !version.matches(promptVersion)) return null
        if (tier.isNotEmpty() && tier !in ClaudeErrorReason.tiers) return null
        if (attempts !in 0..32 || lookups !in 0..32 || corrections !in 0..32 || escalations !in 0..32 ||
            listOf(inputTokens, outputTokens, cacheWriteTokens, cacheReadTokens).any { it !in 0L..100_000_000L }) return null
        if (modelVersion !in models || knownCostMicros !in 0L..1_000_000_000L || pricedCalls !in 0..32 || unknownCostCalls !in 0..32) return null
        if (validationFailures !in 0..32) return null
        if (costMatched && outcome != "confirmed") return null
        if (taskExecutions !in 0..32 || (taskComplete && taskExecutions == 0)) return null
        if (taskExecutions > 0 && outcome !in setOf("proposal_ready", "confirmed")) return null
        if (outcome == "confirmed" && taskExecutions > 0 && !costMatched) return null
        return this
    }

    companion object {
        val skills = setOf("unknown", "reply", "food_proposal", "meal_plan", "app_action", "choice")
        val outcomes = setOf("proposal_ready", "reply_ready", "unresolved", "invalid", "denied", "cancelled", "provider_failure", "local_failure", "confirmed", "user_edited", "discarded", "review_blocked")
        val models = setOf("", "unknown", "mixed", "claude-haiku-5-5", "claude-haiku-4-5", "claude-haiku-4-5-20251001", "claude-sonnet-4-5", "claude-sonnet-4-5-20250929", "claude-sonnet-4-6", "claude-sonnet-5", "claude-sonnet-5-5")
        fun model(value: String?): String = value?.takeIf { it in models && it !in setOf("", "mixed", "unknown") } ?: "unknown"
        val errors = setOf("", "correction_limit", "lookup_limit", "plan_meal_obsolete", "refused", "cut_off", "stopped",
            "local_failure") + ClaudeErrorReason.all
        private val version = Regex("20[0-9]{2}-[0-9]{2}-[0-9]{2}\\.[0-9]{1,3}")
    }
}

/** Mutable, turn-local only; the local proposal key is never serialized or uploaded. */
internal class LearningExecution(private val startNanos: Long = System.nanoTime()) {
    var skill = "unknown"
    var attempts = 0
    var lookups = 0
    var corrections = 0
    var validationFailures = 0
    var committedProposalId: String? = null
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
                priced, unknown + (attempts - priced - unknown).coerceAtLeast(0),
                validationFailures = validationFailures))
}

/** RSI-03: bounded process-local correlation. Keys never enter a TelemetryEvent.
 * Lost/evicted/restarted receipts are unknown, not zero-cost confirmations. */
internal class LearningReceiptStore(private val capacity: Int = 128) {
    private val pending = linkedMapOf<String, LearningSummary>()
    private val retryChains = linkedMapOf<String, LearningSummary>()
    private var epoch = 0L

    @Synchronized fun generation(): Long = epoch

    @Synchronized fun isCurrent(generation: Long): Boolean = generation == epoch

    @Synchronized fun remember(key: String, summary: LearningSummary, generation: Long) {
        if (generation != epoch || summary.outcome != "proposal_ready" || summary.sanitized() == null) return
        pending.remove(key)
        pending[key] = summary
        while (pending.size > capacity.coerceAtLeast(0)) pending.remove(pending.keys.first())
    }

    /** Same local unanswered message ID across explicit retries; never serialized.
     * A missing prefix (restart/eviction/opt-out) remains partial even if the final call is priced. */
    @Synchronized fun recordTurn(turnKey: String, proposalKey: String?, summary: LearningSummary, generation: Long) {
        if (generation != epoch) return
        val previous = retryChains.remove(turnKey).takeIf { summary.retry }
        if (summary.sanitized() == null) return
        val count = (previous?.taskExecutions ?: 0) + 1
        val priced = (previous?.pricedCalls ?: 0) + summary.pricedCalls
        val unknown = (previous?.unknownCostCalls ?: 0) + summary.unknownCostCalls
        val micros = (previous?.knownCostMicros ?: 0L) + summary.knownCostMicros
        val withinBounds = count <= 32 && priced <= 32 && unknown <= 32 && micros <= 1_000_000_000L
        // Overflow or loss never becomes a fully attributed chain.
        val combined = summary.copy(
            taskExecutions = if (withinBounds) count else 1,
            taskComplete = withinBounds && (!summary.retry || previous?.taskComplete == true),
            pricedCalls = if (withinBounds) priced else summary.pricedCalls,
            unknownCostCalls = if (withinBounds) unknown else summary.unknownCostCalls,
            knownCostMicros = if (withinBounds) micros else summary.knownCostMicros,
            modelVersion = if (previous != null && previous.modelVersion != summary.modelVersion) "mixed" else summary.modelVersion,
            promptVersion = if (previous != null && previous.promptVersion != summary.promptVersion) "" else summary.promptVersion,
            tier = if (previous != null && previous.tier != summary.tier) "" else summary.tier,
        )
        when (summary.outcome) {
            "proposal_ready" -> if (proposalKey != null) remember(proposalKey, combined, generation)
            "reply_ready" -> Unit
            else -> {
                retryChains[turnKey] = combined
                while (retryChains.size > capacity.coerceAtLeast(0)) retryChains.remove(retryChains.keys.first())
            }
        }
    }

    @Synchronized fun take(key: String): LearningSummary? = pending.remove(key)

    @Synchronized fun clear() {
        pending.clear()
        retryChains.clear()
        epoch++
    }
}

internal fun learningReviewSummary(outcome: String, promptVersion: String?, model: String?,
    syncPending: Boolean, matched: LearningSummary?): LearningSummary {
    val receipt = matched?.takeIf { outcome == "confirmed" }
    return LearningSummary(skill = "food_proposal", outcome = outcome,
        promptVersion = receipt?.promptVersion ?: promptVersion.orEmpty(),
        tier = receipt?.tier.orEmpty(),
        modelVersion = receipt?.modelVersion ?: LearningSummary.model(model),
        knownCostMicros = receipt?.knownCostMicros ?: 0,
        pricedCalls = receipt?.pricedCalls ?: 0,
        unknownCostCalls = receipt?.unknownCostCalls ?: 0,
        syncPending = syncPending, costMatched = receipt != null,
        taskExecutions = receipt?.taskExecutions ?: 0, taskComplete = receipt?.taskComplete ?: false)
}
