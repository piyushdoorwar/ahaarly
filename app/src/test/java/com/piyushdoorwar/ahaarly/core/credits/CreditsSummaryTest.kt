package com.piyushdoorwar.ahaarly.core.credits

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CreditsSummaryTest {
    @Test
    fun `HA-15 decodes the authoritative credits summary and ignores future fields`() {
        val summary = CreditsSummary.decode(
            """{
              "balanceMicro":12500000,"balanceCredits":12,"openHoldsMicro":500000,
              "lots":[{"id":"lot-1","source":"voucher","initialMicro":20000000,
                "remainingMicro":12000000,"remainingCredits":12,"grantedAt":"2026-12-16T00:00:00Z",
                "expiresAt":"2027-01-15T18:29:59Z"}],
              "today":{"usedMicro":3500000,"dailyCapMicro":10000000,
                "remainingCapMicro":6500000,"resetsAt":"2026-12-16T18:30:00Z"},
              "approximateCosts":{"available":true,"note":null,"typedMealMicro":120000,
                "mealPhotoMicro":450000,"barcodeWebSearchMicro":null},
              "currentTermsVersion":"2026-12-16","termsAccepted":false,
              "hostedAiAvailable":false,
              "recentRequests":[{"requestId":"req-client-1","anthropicRequestId":"req_ant_01",
                "chargedMicro":110000,"status":"completed","startedAt":"2026-12-16T01:00:00Z"}]
            }""".trimIndent(),
        )

        assertEquals(12L, summary.balanceCredits)
        assertEquals("voucher", summary.lots.single().source)
        assertEquals(12_000_000L, summary.lots.single().remainingMicro)
        assertEquals(3_500_000L, summary.today.usedMicro)
        assertEquals(120_000L, summary.approximateCosts.typedMealMicro)
        assertEquals(null, summary.approximateCosts.barcodeWebSearchMicro)
        assertEquals("2026-12-16", summary.currentTermsVersion)
        assertEquals(false, summary.termsAccepted)
        assertEquals("req_ant_01", summary.recentRequests.single().anthropicRequestId)
        assertEquals(110_000L, summary.recentRequests.single().chargedMicro)
    }

    @Test
    fun `HA-15 malformed required summary values fail rather than displaying zeroes`() {
        assertThrows(IllegalArgumentException::class.java) {
            CreditsSummary.decode("""{"balanceCredits":0}""")
        }
    }

    @Test
    fun `HA-28 displays microcredits as truncated two-decimal credits`() {
        assertEquals("12.34", formatCreditAmount(12_349_999))
        assertEquals("0.00", formatCreditAmount(9_999))
        assertEquals("-1.25", formatCreditAmount(-1_259_999))
    }
}
