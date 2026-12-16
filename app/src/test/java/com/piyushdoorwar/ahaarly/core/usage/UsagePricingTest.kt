package com.piyushdoorwar.ahaarly.core.usage

import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class UsagePricingTest {
    private fun call(model: String, input: Long = 10_000, output: Long = 1_000,
        write: Long = 2_000, read: Long = 5_000) = UsageCall(0, "chat", model, input, output, write, read)
    private fun amount(expected: String, actual: BigDecimal?) {
        assertNotNull(actual)
        assertEquals(0, BigDecimal(expected).compareTo(actual))
    }

    @Test fun `telemetry reference pricing charges each token category at the exact model rate`() {
        amount("0.0018", UsagePricing.cost(call("claude-haiku-5-5")))
        amount("0.0355", UsagePricing.cost(call("claude-sonnet-5-5")))
        amount("0.036", UsagePricing.cost(call("claude-sonnet-5")))
        amount("0.018", UsagePricing.cost(call("claude-haiku-4-5-20251001")))
    }

    @Test fun `telemetry reference pricing Haiku threshold includes cached input and uses higher rate for all tokens`() {
        amount("0.001", UsagePricing.cost(call("claude-haiku-5-5", 0, 0, 0, 100_000)))
        amount("0.00500005", UsagePricing.cost(call("claude-haiku-5-5", 0, 0, 0, 100_001)))
        amount("0.050002625", UsagePricing.cost(call("claude-haiku-5-5", 99_999, 0, 5, 0)))
    }

    @Test fun `telemetry reference pricing returns null for unknown models or negative token counts`() {
        assertNull(UsagePricing.cost(call("claude-haiku-5-5-unknown")))
        assertNull(UsagePricing.cost(call("claude-haiku-5-5", input = -1)))
    }
}
