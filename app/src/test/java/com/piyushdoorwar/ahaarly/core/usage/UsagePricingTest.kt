package com.piyushdoorwar.ahaarly.core.usage

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class UsagePricingTest {
    private val day = LocalDate.parse("2026-12-10")
    private fun call(model: String, input: Long = 10_000, output: Long = 1_000,
        write: Long = 2_000, read: Long = 5_000) = UsageCall(0, "chat", model, input, output, write, read)
    private fun amount(expected: String, actual: BigDecimal?) {
        assertNotNull(actual)
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }

    @Test fun `UL-06 charges each token category at the exact model rate`() {
        amount("0.0018", UsagePricing.cost(call("claude-haiku-5-5")))
        amount("0.0355", UsagePricing.cost(call("claude-sonnet-5-5")))
        amount("0.036", UsagePricing.cost(call("claude-sonnet-5")))
        amount("0.018", UsagePricing.cost(call("claude-haiku-4-5-20251001")))
    }
    @Test fun `UL-06 Haiku threshold includes cached input and uses higher rate for all tokens`() {
        amount("0.001", UsagePricing.cost(call("claude-haiku-5-5", 0, 0, 0, 100_000)))
        amount("0.00500005", UsagePricing.cost(call("claude-haiku-5-5", 0, 0, 0, 100_001)))
        amount("0.050002625", UsagePricing.cost(call("claude-haiku-5-5", 99_999, 0, 5, 0)))
    }
    @Test fun `UL-06 unknown prices are not treated as zero and suppress average`() {
        val known = call("claude-haiku-5-5")
        assertNull(UsagePricing.cost(call("claude-haiku-5-5-unknown")))
        val cost = UsagePricing.estimate(listOf(known, call("unknown")), listOf(MealGroup(day, "lunch")), day, day)
        amount("0.0018", cost.knownCost)
        assertEquals(1, cost.unknownCalls)
        assertNull(cost.averagePerMeal)
    }
    @Test fun `UL-06 counts unique in-period meal groups and handles zero meals`() {
        val meals = listOf(MealGroup(day, "lunch"), MealGroup(day, "lunch"), MealGroup(day, "dinner"),
            MealGroup(day.minusDays(1), "lunch"))
        val cost = UsagePricing.estimate(listOf(call("claude-haiku-5-5")), meals, day, day)
        assertEquals(2, cost.mealCount)
        amount("0.0009", cost.averagePerMeal)
        assertNull(UsagePricing.estimate(emptyList(), emptyList(), day, day).averagePerMeal)
        assertNull(UsagePricing.estimate(emptyList(), meals, day, day).averagePerMeal)
        assertEquals("< $" + "0.0001", UsagePricing.usd(BigDecimal("0.00001")))
    }
}
