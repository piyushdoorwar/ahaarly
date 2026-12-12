package com.piyushdoorwar.ahaarly.ui.day

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CopyFeedbackTest {
    @Test fun LK_26_confirmation_is_after_write_and_a_duplicate_does_not_write() = runBlocking {
        val trace = mutableListOf<String>()
        assertEquals(CopyAttemptResult.CONFIRMED, runCopyAttempt(
            claim = { trace.add("claim"); true },
            write = { trace.add("write"); true },
            finish = { trace.add(it); true },
        ))
        assertEquals(listOf("claim", "write", "confirmed"), trace)
        assertEquals(CopyAttemptResult.UNAVAILABLE, runCopyAttempt(
            claim = { false },
            write = { error("duplicate write") },
            finish = { error("duplicate finish") },
        ))
    }

    @Test fun LK_26_failed_or_uncertain_write_never_confirms() = runBlocking {
        var state = ""
        assertEquals(CopyAttemptResult.FAILED, runCopyAttempt(
            claim = { true },
            write = { throw SecurityException("clipboard unavailable") },
            finish = { state = it; true },
        ))
        assertEquals(COPY_FAILED, state)
        assertEquals(CopyAttemptResult.UNCERTAIN, runCopyAttempt(
            claim = { true },
            write = { true },
            finish = { false },
        ))
    }

    @Test fun `an unreadable confirmation leaves the clipboard write unconfirmed`() = runBlocking {
        var writes = 0
        assertEquals(CopyAttemptResult.UNCERTAIN, runCopyAttempt(
            claim = { true },
            write = { writes++; true },
            finish = { throw IllegalStateException("database is closed") },
        ))
        assertEquals(1, writes)
    }
}
