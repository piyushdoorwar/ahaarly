package com.piyushdoorwar.ahaarly.ui.settings

import org.junit.Assert.*
import org.junit.Test

class DriveActionFeedbackTest {
    @Test fun BK_16a_action_is_bound_to_account_and_duplicate_start_is_ignored() {
        val review = DriveActionFeedback("original", DriveDestructiveAction.DISCONNECT)
        assertEquals(review, review.start("different"))
        val working = review.start("original")
        assertTrue(working.busy)
        assertEquals(working, working.start("original"))
        assertEquals(working, working.start("different"))
        assertEquals("Disconnecting Google Drive…", working.action.progress)
        assertEquals("Google Drive disconnected.", working.action.success)
    }

    @Test fun BK_16a_failure_retains_action_and_distinguishes_partial_cloud_deletion() {
        val review = DriveActionFeedback("original", DriveDestructiveAction.DELETE_BACKUPS)
        val failure = review.start("original").fail()
        assertFalse(failure.busy)
        assertEquals(review.accountId, failure.accountId)
        assertEquals(review.action, failure.action)
        assertTrue(failure.error!!.contains("Some cloud copies may already be deleted"))
        assertEquals(failure, failure.start("different"))
        val retry = failure.start("original")
        assertTrue(retry.busy)
        assertNull(retry.error)
        assertEquals("Drive backups deleted.", retry.action.success)
        assertNotEquals(DriveDestructiveAction.DISCONNECT.failure, failure.error)
    }
}
