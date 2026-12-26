package com.piyushdoorwar.ahaarly.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveFeedbackTest {
    @Test fun LK_14_feedback_is_single_use_and_never_replayed() {
        val event = SaveFeedbackEvent(100)
        assertTrue(event.claim(110))
        assertFalse(event.claim(111))
        assertFalse(event.claim(200))
    }

    @Test fun LK_14_unseen_old_receipts_do_not_animate() {
        assertFalse(SaveFeedbackEvent(100).claim(2101))
        assertFalse(SaveFeedbackEvent(100).claim(99))
    }

    @Test fun LK_14_pulse_returns_to_normal_after_200ms() {
        assertEquals(200, SAVE_FEEDBACK_MILLIS)
        assertEquals(1f, savePulse(0f), 0.00001f)
        assertEquals(1.03f, savePulse(.5f), 0.00001f)
        assertEquals(1f, savePulse(1f), 0.00001f)
    }
    @Test fun `LK-73 UC-23 a save speaks through the one bar and a new one replaces it`() {
        var now = 100L
        val messages = Messages()
        val feedback = SavedFoodFeedback(messages) { now }
        feedback.committed()
        val first = requireNotNull(messages.current.value)
        assertEquals("Saved to My Foods", first.text)
        assertTrue(first.opensMyFoods && requireNotNull(first.saved).claim(now))
        now += 20
        feedback.committed(edit = true)
        val second = requireNotNull(messages.current.value)
        assertEquals("Saved changes to My Foods", second.text)
        messages.end(first)
        assertEquals("A stale timer cannot end the newer one", second, messages.current.value)
    }
}
