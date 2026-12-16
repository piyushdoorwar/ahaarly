package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.credits.ApproximateCreditCosts
import com.piyushdoorwar.ahaarly.core.credits.CreditsSummary
import com.piyushdoorwar.ahaarly.core.credits.DailyCreditUse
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
    )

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
}
