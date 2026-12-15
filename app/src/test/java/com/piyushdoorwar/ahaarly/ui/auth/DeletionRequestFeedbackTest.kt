package com.piyushdoorwar.ahaarly.ui.auth

import org.junit.Assert.*
import org.junit.Test

class DeletionRequestFeedbackTest {
    @Test fun GA_L2a_repeated_failure_and_retry_do_not_unlock_pending_confirmation() {
        val open = DeletionRequestFeedback().open()
        var state = open
        repeat(3) {
            val pending = state.start(false)
            assertTrue(pending.busy)
            assertNull(pending.error)
            assertEquals(pending, pending.dismiss())
            assertEquals(pending, pending.start(false))
            state = pending.fail()
            assertTrue(state.dialogOpen)
            assertFalse(state.busy)
            assertNotNull(state.error)
            assertEquals(state, state.fail())
            assertEquals(state, state.start(true))
        }
        assertEquals(DeletionRequestFeedback(), state.dismiss())
    }

    @Test fun GA_L2a_requires_confirmation_and_blocks_duplicate_submission_or_dismissal() {
        val idle = DeletionRequestFeedback()
        assertEquals(idle, idle.start(false))
        val open = idle.open()
        assertTrue(open.dialogOpen)
        assertEquals(open, open.start(true))
        val working = open.start(false)
        assertTrue(working.dialogOpen)
        assertTrue(working.busy)
        assertEquals(working, working.start(false))
        assertEquals(working, working.dismiss())
        assertEquals(working, working.open())
    }

    @Test fun GA_L2a_failure_retains_context_and_allows_retry_or_cancel() {
        val failure = DeletionRequestFeedback().open().start(false).fail()
        assertTrue(failure.dialogOpen)
        assertFalse(failure.busy)
        assertNotNull(failure.error)
        assertEquals(DeletionRequestFeedback(), failure.dismiss())
        val retry = failure.start(false)
        assertTrue(retry.busy)
        assertNull(retry.error)
        assertTrue(retry.dialogOpen)
    }
}
