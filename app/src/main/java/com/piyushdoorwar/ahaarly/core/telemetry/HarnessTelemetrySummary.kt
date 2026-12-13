package com.piyushdoorwar.ahaarly.core.telemetry

import kotlinx.serialization.Serializable

/**
 * RSI-21: one bounded, anonymous observed task summary. No IDs, receipts, arguments,
 * graph content or synthetic measurements. Null means unknown, never zero.
 * No producer is registered until the native pilot is separately approved.
 */
@Serializable
data class HarnessTelemetrySummary(
    val skill: String,
    val graphVersion: Int,
    val skillVersion: Int,
    val mode: String,
    val modelVersion: String,
    val eligible: Int,
    val executed: Int,
    val skipped: Int,
    val fallbacks: Int,
    val invalidations: Int,
    val guardContext: Int,
    val guardAccess: Int,
    val guardBudget: Int,
    val guardAmbiguity: Int,
    val guardResult: Int,
    val providerCalls: Int?,
    val totalTokens: Long?,
    val costMicros: Long?,
    val latencyMs: Long?,
    val successful: Boolean?,
    val corrections: Int?,
    val duplicates: Int?,
) {
    fun sanitized(): HarnessTelemetrySummary? {
        if (skill !in setOf("food_log", "saved_food_lookup") || graphVersion != 1 || skillVersion != 1 ||
            mode !in setOf("baseline", "optimized") || modelVersion !in LearningSummary.models || modelVersion.isEmpty())
            return null
        val guards = listOf(guardContext, guardAccess, guardBudget, guardAmbiguity, guardResult)
        if ((guards + listOf(eligible, executed, skipped, fallbacks, invalidations)).any { it !in 0..32 } ||
            guards.sum() > 32 || executed > eligible || skipped > executed ||
            (mode == "baseline" && (executed != 0 || skipped != 0))) return null
        if (providerCalls != null && providerCalls !in 0..32 ||
            totalTokens != null && totalTokens !in 0L..400_000_000L ||
            costMicros != null && costMicros !in 0L..1_000_000_000L ||
            latencyMs != null && latencyMs !in 0L..3_600_000L ||
            corrections != null && corrections !in 0..32 ||
            duplicates != null && duplicates !in 0..32) return null
        if (providerCalls == 0 && ((totalTokens ?: 0) != 0L || (costMicros ?: 0) != 0L)) return null
        return this
    }
}
