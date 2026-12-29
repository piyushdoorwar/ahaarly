package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.credits.ApproximateCreditCosts
import com.piyushdoorwar.ahaarly.core.credits.CreditsSummary
import com.piyushdoorwar.ahaarly.core.credits.DailyCreditUse
import com.piyushdoorwar.ahaarly.core.credits.VoucherRedemptionReceipt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CreditsLoadStateTest {
    private val summary = CreditsSummary(
        balanceCredits = 14,
        lots = emptyList(),
        today = DailyCreditUse(0, 1_000_000, 1_000_000, "2026-12-17T18:30:00Z"),
        approximateCosts = ApproximateCreditCosts(available = false, note = "Costs depend on use"),
        currentTermsVersion = "2026-12-16",
        termsAccepted = false,
    )

    @Test
    fun `NV-12a cold start and failed refresh retain only the current account summary`() {
        val scope = com.piyushdoorwar.ahaarly.core.credits.CreditsCacheScope("account-a", "generation-1")
        val cache = com.piyushdoorwar.ahaarly.core.credits.RememberedCredits.from(scope, summary)
        val raw = kotlinx.serialization.json.Json.encodeToString(
            com.piyushdoorwar.ahaarly.core.credits.RememberedCredits.serializer(), cache)
        val restored = kotlinx.serialization.json.Json.decodeFromString(
            com.piyushdoorwar.ahaarly.core.credits.RememberedCredits.serializer(), raw)
        val cold = CreditsLoadState().forScope(scope, restored.forScope(scope))
        assertEquals(summary, cold.summary)
        assertEquals(summary, cold.refreshing().failed("Offline").summary)
        assertEquals(9L, cold.loaded(summary.copy(balanceCredits = 9)).summary?.balanceCredits)
        assertEquals(null, cold.forScope(null, null).summary)
        assertEquals(null, restored.forScope(scope.copy(accountId = "account-b")))
        assertEquals(null, restored.forScope(scope.copy(generation = "generation-2")))
        assertEquals(null, cold.forScope(scope.copy(generation = "generation-2"), null).summary)
    }

    @Test
    fun `UC-27 a remembered balance says when it was read, and an answer resets it`() {
        val now = java.time.ZonedDateTime.parse("2026-12-29T18:00:00+05:30[Asia/Kolkata]")
        fun at(text: String) = java.time.ZonedDateTime.parse(text).toInstant().toEpochMilli()
        assertEquals("Last updated 14:05", lastUpdated(at("2026-12-29T14:05:00+05:30"), now))
        assertEquals("Last updated 28 Dec, 23:50", lastUpdated(at("2026-12-28T23:50:00+05:30"), now))
        assertEquals(null, lastUpdated(null, now))
        val scope = com.piyushdoorwar.ahaarly.core.credits.CreditsCacheScope("account-a", "generation-1")
        val remembered = CreditsLoadState().forScope(scope, summary, 5L)
        assertEquals(5L, remembered.updatedAt)
        assertEquals(5L, remembered.refreshing().failed("No").updatedAt)
        assertEquals(9L, remembered.loaded(summary, 9L).forScope(scope, summary, 5L).updatedAt)
    }

    @Test
    fun `HA-15 refresh failure preserves the last summary and exposes retryable error`() {
        val failed = CreditsLoadState(summary = summary).refreshing().failed("Connection failed")

        assertFalse(failed.loading)
        assertEquals(summary, failed.summary)
        assertEquals("Connection failed", failed.error)
    }

    @Test
    fun `HA-15 successful refresh replaces stale summary and clears error`() {
        val refreshed = CreditsLoadState(summary = summary, error = "Previous failure")
            .refreshing()
            .loaded(summary.copy(balanceCredits = 9))

        assertFalse(refreshed.loading)
        assertEquals(9L, refreshed.summary?.balanceCredits)
        assertEquals(null, refreshed.error)
    }

    @Test
    fun `HA-15 refresh begins without discarding existing data`() {
        val refreshing = CreditsLoadState(summary = summary).refreshing()

        assertTrue(refreshing.loading)
        assertEquals(summary, refreshing.summary)
        assertEquals(null, refreshing.error)
    }

    @Test
    fun `HA-15 auth failures ask the user to sign in and other failures do not expose response details`() {
        assertEquals("Sign in again to view credits.", creditsLoadError(401))
        assertEquals("Sign in again to view credits.", creditsLoadError(403))
        assertEquals("Couldn't load credits. Check your connection and retry.", creditsLoadError(500))
        assertEquals("Couldn't load credits. Check your connection and retry.", creditsLoadError(null))
    }

    @Test
    fun `HA-41 redemption outcomes preserve receipt and require renewed consent after a version conflict`() {
        val receipt = VoucherRedemptionReceipt(
            creditsAdded = 100,
            creditsAddedMicro = 100_000_000,
            expiresAt = "2027-02-14T18:29:59Z",
            debtRepaidMicro = 0,
            balanceMicro = 100_000_000,
            balanceCredits = 100,
            acceptedTermsVersion = "2026-12-16",
        )
        val success = VoucherRedemptionState().withCode("AHRL-1234-5678-9ABC").started().succeeded(receipt)
        val conflict = VoucherRedemptionState().withCode("AHRL-1234-5678-9ABC").started()
            .failed("Review the current Terms again.", termsVersionConflict = true)

        assertFalse(success.submitting)
        assertEquals(receipt, success.receipt)
        assertEquals("", success.code)
        assertTrue(conflict.termsVersionConflict)
        assertEquals(null, conflict.receipt)
        assertEquals("AHRL-1234-5678-9ABC", conflict.code)
    }

    @Test
    fun `HA-41 redemption errors are generic and include safe rate-limit timing`() {
        assertEquals("This code can't be used", voucherRedemptionError(400, "voucher_invalid", null))
        assertEquals("Voucher redemption isn't available yet.", voucherRedemptionError(404, "not_found", null))
        assertEquals("Voucher redemption is unavailable right now.", voucherRedemptionError(503, "service_unavailable", null))
        assertEquals("Too many requests. Try again in 2 minutes.", voucherRedemptionError(429, "rate_limited", 61))
        assertEquals(
            "Couldn't redeem the voucher. Your code is still here; retry when online.",
            voucherRedemptionError(500, "secret_server_detail", null),
        )
    }

    @Test
    fun `HA-48 a waiting voucher page starts with no code, a fresh key and the voucher kept on failure`() {
        val voucher = com.piyushdoorwar.ahaarly.core.credits.WaitingVoucher("v-1", 100, 60, "2027-03-19T18:29:59Z", "7KQ2")
        val typed = VoucherRedemptionState().withCode("AHRL-1234-5678-9ABC")
        val ready = typed.forVoucher(voucher)
        assertEquals("", ready.code)
        assertEquals(voucher, ready.voucher)
        assertTrue(ready.requestId != typed.requestId)
        val failed = ready.started().failed("This code can't be used")
        assertEquals(voucher, failed.voucher)
        assertEquals(ready.requestId, failed.requestId)
    }
}
