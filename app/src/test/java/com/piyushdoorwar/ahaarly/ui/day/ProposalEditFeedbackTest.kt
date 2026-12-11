package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.*
import org.junit.Test

class ProposalEditFeedbackTest {
    @Test fun CF_04a_apply_locks_submission_and_duplicate_remove_does_not_replace_attempt() {
        val started = ProposalEditFeedback().begin(ProposalEditOperation.APPLY)
        assertTrue(started.busy)
        assertFalse(started.canSubmit)
        assertEquals("Applying changes…", started.operation?.progress)
        assertEquals(started, started.begin(ProposalEditOperation.REMOVE))
    }

    @Test fun CF_04a_remove_failure_allows_retry_and_clears_old_error_on_start() {
        val failed = ProposalEditFeedback().begin(ProposalEditOperation.REMOVE)
            .failed(ProposalEditFailure("Couldn't remove this item. Try again."))
        assertFalse(failed.busy)
        assertTrue(failed.canSubmit)
        assertNotNull(failed.error)
        val retry = failed.begin(ProposalEditOperation.REMOVE)
        assertTrue(retry.busy)
        assertNull(retry.error)
        assertEquals("Removing…", retry.operation?.progress)
    }

    @Test fun CF_04a_stale_failure_requires_reopening() {
        val failed = ProposalEditFeedback().begin(ProposalEditOperation.APPLY)
            .failed(ProposalEditFailure("This proposal has changed.", stale = true))
        assertFalse(failed.busy)
        assertFalse(failed.canSubmit)
        assertEquals(failed, failed.begin(ProposalEditOperation.APPLY))
        assertEquals(failed, failed.begin(ProposalEditOperation.REMOVE))
        assertTrue(ProposalEditFeedback().canSubmit)
    }
}
