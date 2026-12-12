package com.piyushdoorwar.ahaarly.ui.settings

import org.junit.Assert.*
import org.junit.Test

class UsageClearFeedbackTest {
    @Test fun UL_05a_confirmation_guards_duplicate_requests_and_dismissal() {
        val idle = UsageClearFeedback()
        assertEquals(idle, idle.start())
        val confirmation = idle.open()
        assertTrue(confirmation.dialogOpen)
        assertEquals(idle, confirmation.dismiss())
        val working = confirmation.start()
        assertTrue(working.busy)
        assertTrue(working.dialogOpen)
        assertFalse(working.cleared)
        assertEquals(working, working.start())
        assertEquals(working, working.dismiss())
        assertEquals(working, working.open())
    }

    @Test fun UL_05a_failure_is_retryable_and_success_closes_confirmation() {
        val working = UsageClearFeedback().open().start()
        val failure = working.fail()
        assertTrue(failure.dialogOpen)
        assertFalse(failure.busy)
        assertNotNull(failure.error)
        assertFalse(failure.cleared)
        assertEquals(UsageClearFeedback(), failure.dismiss())
        val retry = failure.start()
        assertTrue(retry.busy)
        assertNull(retry.error)
        val success = retry.succeed()
        assertFalse(success.dialogOpen)
        assertFalse(success.busy)
        assertTrue(success.cleared)
        assertNull(success.error)
        assertFalse(success.open().cleared)
    }
}
