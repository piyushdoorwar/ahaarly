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
    @org.junit.Test fun committed_confirmation_replaces_old_event_without_stale_dismissal() {
        var now = 100L
        val feedback = SavedFoodFeedback { now }
        org.junit.Assert.assertNull(feedback.event.value)
        feedback.committed()
        val first = requireNotNull(feedback.event.value)
        org.junit.Assert.assertEquals("Saved to My Foods", first.text)
        org.junit.Assert.assertTrue(first.claim(now))
        now += 20
        feedback.committed(edit = true)
        val second = requireNotNull(feedback.event.value)
        org.junit.Assert.assertEquals("Saved changes to My Foods", second.text)
        feedback.dismiss(first)
        org.junit.Assert.assertSame(second, feedback.event.value)
        org.junit.Assert.assertTrue(second.claim(now))
        org.junit.Assert.assertFalse(second.claim(now))
        org.junit.Assert.assertFalse(second.isFresh(now + 2001))
        feedback.dismiss(second)
        org.junit.Assert.assertNull(feedback.event.value)
    }
}
