package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.telemetry.ClaudeErrorReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyFailureTest {
    @Test
    fun `FR-04 each reason says what to do`() {
        assertTrue(ReplyFailure.message(ClaudeErrorReason.AUTH).contains("key"))
        assertTrue(ReplyFailure.message(ClaudeErrorReason.NETWORK).contains("connection"))
        assertEquals(ReplyFailure.message(ClaudeErrorReason.OVERLOADED), ReplyFailure.message(ClaudeErrorReason.SERVER_ERROR))
        assertTrue(ReplyFailure.message(ClaudeErrorReason.INVALID_REQUEST).contains("app problem"))
        assertEquals(ReplyFailure.message(null), ReplyFailure.message(ClaudeErrorReason.INTERRUPTED))
        assertTrue(ReplyFailure.needsKey(ClaudeErrorReason.AUTH))
        assertTrue(ReplyFailure.needsKey(ReplyFailure.MISSING_KEY))
    }

    @Test
    fun `CL-12 request problems and app failures keep the detail line, transient failures do not`() {
        listOf(
            ClaudeErrorReason.GRAMMAR_TOO_LARGE, ClaudeErrorReason.PROMPT_TOO_LONG, ClaudeErrorReason.INVALID_TOOL_SCHEMA,
            ClaudeErrorReason.INVALID_REQUEST, ClaudeErrorReason.MODEL_NOT_FOUND, ClaudeErrorReason.OTHER,
        ).forEach { assertTrue(it, ReplyFailure.showsDetail(it)) }
        listOf(
            ClaudeErrorReason.AUTH, ClaudeErrorReason.RATE_LIMITED, ClaudeErrorReason.OVERLOADED, ClaudeErrorReason.NETWORK,
            ClaudeErrorReason.INTERRUPTED, ReplyFailure.MISSING_KEY, ReplyFailure.CUT_OFF, null,
        ).forEach { assertFalse(it.toString(), ReplyFailure.showsDetail(it)) }
    }
}
