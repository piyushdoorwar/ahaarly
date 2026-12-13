package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.*
import org.junit.Test

class PlanSuggestionFeedbackTest {
    @Test fun `MP-40 LK-24 generation feedback never claims a saved plan`() {
        val text = "Plan today's meals"
        assertTrue(planSuggestionFeedback(text, false, false, null).enabled)
        val pending = planSuggestionFeedback(text, true, true, null)
        assertFalse(pending.enabled)
        assertEquals("Generating meal plan…", pending.label)
        assertTrue(pending.detail!!.contains("Nothing is logged"))
        assertFalse(planSuggestionFeedback(text, true, false, null).enabled)
        val failed = planSuggestionFeedback(text, false, false, "Check AI setup")
        assertTrue(failed.enabled)
        assertEquals("Retry plan generation", failed.label)
        assertEquals("Check AI setup", failed.detail)
    }
}
