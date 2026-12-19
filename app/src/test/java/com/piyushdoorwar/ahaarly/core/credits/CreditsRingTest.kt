package com.piyushdoorwar.ahaarly.core.credits

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CreditsRingTest {
    private fun lot(initial: Long, remaining: Long) =
        CreditLot("lot-$initial-$remaining", "voucher", remaining * 1_000_000, "2027-01-15T18:29:59Z", initial * 1_000_000)

    private fun summary(balance: Long, vararg lots: CreditLot) = CreditsSummary(
        balanceCredits = balance / 1_000_000,
        balanceMicro = balance,
        lots = lots.toList(),
        today = DailyCreditUse(0, 10_000_000, 10_000_000, "2026-12-17T18:30:00Z"),
        approximateCosts = ApproximateCreditCosts(available = false),
        currentTermsVersion = "2026-12-16",
        termsAccepted = true,
    )

    @Test
    fun `NV-12 percentage left is the balance over the granted total of lots that still hold credit`() {
        assertEquals(62, creditsRing(summary(125_000_000, lot(200, 125))).percent)
        // A spent lot drops out once empty, so a fresh voucher reads 100.
        assertEquals(100, creditsRing(summary(100_000_000, lot(100, 0), lot(100, 100))).percent)
        assertEquals(100, creditsRing(summary(150_000_000, lot(100, 100))).percent)
        assertEquals(0, creditsRing(summary(999_999, lot(100, 1))).percent)
    }

    @Test
    fun `NV-12 decodes the server's balance and lot amounts`() {
        val decoded = CreditsSummary.decode(
            """{"balanceMicro":12500000,"balanceCredits":12,
              "lots":[{"id":"lot-1","source":"voucher","initialMicro":20000000,"remainingMicro":12500000,
                "expiresAt":"2027-01-15T18:29:59Z"}],
              "today":{"usedMicro":0,"dailyCapMicro":10000000,"remainingCapMicro":10000000,"resetsAt":"2026-12-16T18:30:00Z"},
              "approximateCosts":{"available":false},"currentTermsVersion":"2026-12-16","termsAccepted":true}""",
        )
        assertEquals(62, creditsRing(decoded).percent)
    }

    @Test
    fun `NV-12 ring states and labels`() {
        val unknown = creditsRing(null)
        assertEquals(CreditsRingState.Unknown, unknown.state)
        assertNull(unknown.percent)
        assertEquals("Credits, not loaded. Open Credits", unknown.label)
        val none = creditsRing(summary(0))
        assertEquals(CreditsRingState.None, none.state)
        assertEquals("Credits: none left. Open Credits", none.label)
        assertEquals(CreditsRingState.None, creditsRing(summary(-5_000_000, lot(10, 1))).state)
        val low = creditsRing(summary(10_000_000, lot(100, 10)))
        assertEquals(CreditsRingState.Low, low.state)
        assertEquals("Credits: 10% left, running low. Open Credits", low.label)
        val ok = creditsRing(summary(11_000_000, lot(100, 11)))
        assertEquals(CreditsRingState.Ok, ok.state)
        assertEquals("Credits: 11% left. Open Credits", ok.label)
    }

    @Test
    fun `HA-48 NV-12 a waiting voucher adds a dot and says so in the label`() {
        val waiting = summary(125_000_000, lot(200, 125)).copy(
            waitingVouchers = listOf(WaitingVoucher("v-1", 100, 60, "2027-03-19T18:29:59Z", "7KQ2")),
        )
        val ring = creditsRing(waiting)
        assertEquals(true, ring.voucherWaiting)
        assertEquals("Credits: 62% left, voucher waiting. Open Credits", ring.label)
        val none = creditsRing(summary(0).copy(waitingVouchers = waiting.waitingVouchers))
        assertEquals("Credits: none left, voucher waiting. Open Credits", none.label)
        assertEquals(false, creditsRing(summary(125_000_000, lot(200, 125))).voucherWaiting)
    }

    @Test
    fun `HA-48 the summary decodes waiting vouchers and the app words them in IST`() {
        val decoded = CreditsSummary.decode(
            """{"balanceMicro":0,"balanceCredits":0,"lots":[],
              "today":{"usedMicro":0,"dailyCapMicro":10000000,"remainingCapMicro":10000000,"resetsAt":"2026-12-16T18:30:00Z"},
              "approximateCosts":{"available":false},"currentTermsVersion":"2026-12-16","termsAccepted":false,
              "waitingVouchers":[{"id":"v-1","credits":100,"validityDays":60,"redeemBy":"2027-03-19T18:29:59Z","codeLast4":"7KQ2"}]}""",
        )
        val voucher = decoded.waitingVouchers.single()
        assertEquals(100, voucher.credits)
        assertEquals("Lasts 60 days after you redeem it. Redeem by 19 Mar 2027.", waitingVoucherLine(voucher))
        assertEquals("1 voucher waiting", waitingVouchersLine(1))
        assertEquals("2 vouchers waiting", waitingVouchersLine(2))
        // An older server sends no list.
        assertEquals(emptyList<WaitingVoucher>(), CreditsSummary.decode(
            """{"balanceCredits":0,"lots":[],
              "today":{"usedMicro":0,"dailyCapMicro":1,"remainingCapMicro":1,"resetsAt":"2026-12-16T18:30:00Z"},
              "approximateCosts":{"available":false},"currentTermsVersion":"2026-12-16","termsAccepted":true}""",
        ).waitingVouchers)
    }
}
