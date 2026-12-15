package com.piyushdoorwar.ahaarly.ui.auth

import com.piyushdoorwar.ahaarly.core.auth.DeletionReceipt
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DeletionSubmissionTest {
    @Test fun `RSI-05 ambiguous transport server and session responses never clear recovery marker`() = runBlocking {
        val errors = listOf(IOException("lost response"), BackendAuthClient.AuthHttpException(503, null),
            BackendAuthClient.AuthHttpException(401, null), BackendAuthClient.AuthHttpException(403, null))
        for (error in errors) {
            var marked = false
            var attempts = 0
            val result = submitDeletionWithRecovery(
                { marked = true }, { fail("must retain marker") },
                { assertTrue(marked); attempts++; throw error })
            assertEquals(DeletionSubmission.Verify, result)
            assertTrue(marked)
            assertEquals(1, attempts)
        }
    }

    @Test fun `GA-L2a definite rejection clears marker while accepted receipt retains it`() = runBlocking {
        for (code in listOf(429, BackendAuthClient.UPDATE_REQUIRED)) {
            var marked = false
            assertEquals(DeletionSubmission.Rejected, submitDeletionWithRecovery(
                { marked = true }, { marked = false }, { throw BackendAuthClient.AuthHttpException(code, null) }))
            assertFalse(marked)
        }
        val receipt = DeletionReceipt("fixture-reference", "2026-12-15")
        var marked = false
        assertEquals(DeletionSubmission.Accepted(receipt), submitDeletionWithRecovery(
            { marked = true }, { fail("must retain marker until verified sign-in") }, { receipt }))
        assertTrue(marked)
    }

    @Test fun `RSI-05 failed marker prevents dispatch and cancellation leaves marker`() = runBlocking {
        assertEquals(DeletionSubmission.Verify, submitDeletionWithRecovery(
            { throw IOException("storage") }, { fail("no clear") }, { error("no dispatch") }))
        var marked = false
        try {
            submitDeletionWithRecovery({ marked = true }, { fail("no clear") }, { throw CancellationException("stop") })
            fail("expected cancellation")
        } catch (_: CancellationException) {
            assertTrue(marked)
        }
        assertEquals(DeletionSubmission.Verify, submitDeletionWithRecovery(
            {}, { throw IOException("storage") }, { throw BackendAuthClient.AuthHttpException(429, null) }))
        assertEquals(DeletionSubmission.Verify, submitDeletionWithRecovery(
            {}, { fail("no clear") }, { DeletionReceipt("", "") }))
    }
}
