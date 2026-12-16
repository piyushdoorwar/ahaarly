package com.piyushdoorwar.ahaarly.core.usage

import java.math.BigDecimal

/** Internal reference USD per million tokens for learning telemetry (OB-L2, RSI-01) and offline replay tests only. */
internal data class TokenPrices(
    val input: BigDecimal, val output: BigDecimal, val cacheWrite: BigDecimal, val cacheRead: BigDecimal,
) {
    constructor(input: String, output: String, cacheWrite: String, cacheRead: String) :
        this(BigDecimal(input), BigDecimal(output), BigDecimal(cacheWrite), BigDecimal(cacheRead))

    fun cost(call: UsageCall): BigDecimal = (
        input.multiply(BigDecimal.valueOf(call.input)) +
            output.multiply(BigDecimal.valueOf(call.output)) +
            cacheWrite.multiply(BigDecimal.valueOf(call.cacheWrite)) +
            cacheRead.multiply(BigDecimal.valueOf(call.cacheRead))
        ).movePointLeft(6)
}

/** Minimal internal reference table for learning telemetry; never shown in the app UI (UL-07, HA-20). */
internal object UsagePricing {
    private val haiku55 = TokenPrices("0.10", "0.50", "0.125", "0.01")
    private val haiku55Long = TokenPrices("0.50", "2.50", "0.625", "0.05")
    private val haiku45 = TokenPrices("1", "5", "1.25", "0.10")
    private val sonnet45 = TokenPrices("3", "15", "3.75", "0.30")
    private val prices = mapOf(
        "claude-haiku-4-5" to haiku45,
        "claude-haiku-4-5-20251001" to haiku45,
        "claude-sonnet-4-5" to sonnet45,
        "claude-sonnet-4-5-20250929" to sonnet45,
        "claude-sonnet-4-6" to sonnet45,
        "claude-sonnet-5" to TokenPrices("2", "10", "2.50", "0.20"),
        "claude-sonnet-5-5" to TokenPrices("2", "10", "2.50", "0.10"),
    )

    fun cost(call: UsageCall): BigDecimal? {
        if (listOf(call.input, call.output, call.cacheWrite, call.cacheRead).any { it < 0 }) return null
        val rate = if (call.model == "claude-haiku-5-5") {
            // Prompt length includes uncached input, writes and reads. All tokens use the selected tier.
            val prompt = BigDecimal.valueOf(call.input) + BigDecimal.valueOf(call.cacheWrite) + BigDecimal.valueOf(call.cacheRead)
            if (prompt > BigDecimal.valueOf(100_000)) haiku55Long else haiku55
        } else prices[call.model]
        return rate?.cost(call)
    }
}
