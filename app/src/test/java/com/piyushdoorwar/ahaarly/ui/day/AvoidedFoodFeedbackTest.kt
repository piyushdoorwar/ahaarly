package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.*
import org.junit.Test

class AvoidedFoodFeedbackTest {
    @Test fun `MP-35 LK-24 pending feedback belongs only to the selected offer`() {
        val saving = avoidedFoodFeedback("okra", "confirming_preference", true, true, false, null)
        assertTrue(saving.pending)
        assertTrue(saving.open)
        assertFalse(saving.enabled)
        assertEquals("Saving preference…", saving.detail)
        val dismissing = avoidedFoodFeedback("okra", "ready", true, true, true, null)
        assertEquals("Dismissing…", dismissing.detail)
        val other = avoidedFoodFeedback("peas", "ready", true, false, false, null)
        assertFalse(other.pending)
        assertFalse(other.enabled)
        assertEquals("Wait for the current action to finish.", other.detail)
    }

    @Test fun `RSI-07 LK-20 only persisted terminal states report success and uncertainty never retries`() {
        val confirmed = avoidedFoodFeedback("okra", "confirmed", true, true, false, null)
        assertEquals("Added okra to foods you avoid", confirmed.title)
        assertFalse(confirmed.open)
        assertEquals("Not added", avoidedFoodFeedback("okra", "dismissed", false, false, false, null).title)
        val interrupted = avoidedFoodFeedback("okra", "confirming_preference", false, false, false, null)
        assertFalse(interrupted.open)
        assertFalse(interrupted.enabled)
        assertEquals("Check Foods I avoid in Profile before trying again.", interrupted.detail)
        val rejected = avoidedFoodFeedback("okra", "ready", false, true, false, "Known rejection")
        assertTrue(rejected.enabled)
        assertTrue(rejected.failed)
        assertEquals("Known rejection", rejected.detail)
    }
}
