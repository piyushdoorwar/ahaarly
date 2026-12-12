package com.piyushdoorwar.ahaarly.ui.settings

import org.junit.Assert.*
import org.junit.Test

class KeyRemovalFeedbackTest {
    @Test fun ST_05b_confirmation_guards_and_failure_before_deletion() {
        val idle = KeyRemovalFeedback()
        assertEquals(idle, idle.start())
        val working = idle.open().start()
        assertTrue(working.busy)
        assertEquals(working, working.start())
        assertEquals(working, working.dismiss())
        assertEquals(working, working.succeed())
        val failure = working.fail()
        assertTrue(failure.dialogOpen)
        assertFalse(failure.busy)
        assertFalse(failure.keyDeleted)
        assertNotNull(failure.error)
        assertEquals(idle, failure.dismiss())
        assertNull(failure.start().error)
    }

    @Test fun ST_05b_partial_success_is_visible_and_retryable_after_cancel() {
        val failure = KeyRemovalFeedback().open().start().deleted().fail()
        assertTrue(failure.keyDeleted)
        assertFalse(failure.completed)
        assertTrue(failure.dialogOpen)
        assertTrue(failure.error!!.contains("Key removed"))
        val dismissed = failure.dismiss()
        assertFalse(dismissed.dialogOpen)
        assertTrue(dismissed.keyDeleted)
        val retry = dismissed.open().start()
        assertTrue(retry.busy)
        assertTrue(retry.keyDeleted)
        assertNull(retry.error)
        assertEquals(retry, retry.dismiss())
        val done = retry.deleted().succeed()
        assertTrue(done.completed)
        assertTrue(done.keyDeleted)
        assertFalse(done.dialogOpen)
        assertFalse(done.busy)
        assertNull(done.error)
        assertFalse(done.open().keyDeleted)
    }
}
