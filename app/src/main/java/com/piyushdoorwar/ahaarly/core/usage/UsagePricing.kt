package com.piyushdoorwar.ahaarly.core.usage

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** UL-06: USD per million tokens, global standard Messages API; five-minute writes. */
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

internal data class MealGroup(val day: LocalDate, val mealType: String)
internal data class CostEstimate(val knownCost: BigDecimal, val knownCalls: Int, val unknownCalls: Int, val mealCount: Int) {
    val averagePerMeal: BigDecimal? get() = if (knownCalls > 0 && unknownCalls == 0 && mealCount > 0)
        knownCost.divide(BigDecimal.valueOf(mealCount.toLong()), 12, RoundingMode.HALF_UP) else null
}

/** Reviewed from Anthropic's official pricing page. Update before every release, not from memory. */
internal object UsagePricing {
    const val CHECKED_ON = "2026-12-11"
    const val PRICING_URL = "https://platform.claude.com/docs/en/about-claude/pricing"
    const val CONSOLE_URL = "https://platform.claude.com/"
    const val ESTIMATE_NOTE = "Estimate. Anthropic's console shows what you are billed."
    const val SETUP_NOTE = "Anthropic bills you directly. Cost depends on use; representative daily and photo estimates are not yet available."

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

    fun estimate(calls: List<UsageCall>, meals: List<MealGroup>, first: LocalDate, last: LocalDate): CostEstimate {
        val costs = calls.map(::cost)
        val known = costs.filterNotNull()
        return CostEstimate(known.fold(BigDecimal.ZERO, BigDecimal::add), known.size, costs.size - known.size,
            meals.filter { it.day in first..last }.distinct().size)
    }

    /** Keep very small non-zero amounts visible instead of implying that they were free. */
    fun usd(value: BigDecimal): String = when {
        value.signum() == 0 -> "$" + "0.00"
        value < BigDecimal("0.0001") -> "< $" + "0.0001"
        else -> "$" + value.setScale(if (value < BigDecimal.ONE) 4 else 2, RoundingMode.HALF_UP).toPlainString()
    }
}
