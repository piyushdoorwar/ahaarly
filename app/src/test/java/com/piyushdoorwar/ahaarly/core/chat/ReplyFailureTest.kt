package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.telemetry.ClaudeErrorReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyFailureTest {
    @Test
    fun `FR-04 each reason says what to do`() {
        assertTrue(ReplyFailure.message(ClaudeErrorReason.AUTH).contains("sign-in"))
        assertTrue(ReplyFailure.message(ClaudeErrorReason.NETWORK).contains("connection"))
        assertEquals(ReplyFailure.message(ClaudeErrorReason.OVERLOADED), ReplyFailure.message(ClaudeErrorReason.SERVER_ERROR))
        assertTrue(ReplyFailure.message(ClaudeErrorReason.INVALID_REQUEST).contains("app problem"))
        assertEquals(ReplyFailure.message(null), ReplyFailure.message(ClaudeErrorReason.INTERRUPTED))
        assertFalse(ReplyFailure.needsCredits(ClaudeErrorReason.AUTH))
        assertTrue(ReplyFailure.needsCredits(ClaudeErrorReason.INSUFFICIENT_CREDITS))
    }

    @Test
    fun `HA-71 hosted AI errors show safe actionable copy`() {
        assertEquals("Not enough credits. Redeem a voucher to continue.",
            ReplyFailure.message(ClaudeErrorReason.INSUFFICIENT_CREDITS))
        assertEquals("Daily AI limit reached. It resets at midnight.",
            ReplyFailure.message(ClaudeErrorReason.DAILY_LIMIT))
        assertEquals("AI is paused right now. Logging without AI still works.",
            ReplyFailure.message(ClaudeErrorReason.AI_PAUSED))
        assertEquals("AI is not available for this account.",
            ReplyFailure.message(ClaudeErrorReason.AI_BLOCKED))
    }

    @Test fun RSI_06_ambiguous_product_requires_changed_evidence_not_retry() {
        assertFalse(ReplyFailure.canRetry(ReplyFailure.AMBIGUOUS_PRODUCT))
        assertTrue(ReplyFailure.message(ReplyFailure.AMBIGUOUS_PRODUCT).contains("Discard"))
    }

    @Test fun MP_26a_obsolete_meal_requests_cannot_retry() {
        assertFalse(ReplyFailure.canRetry(ReplyFailure.PLAN_MEAL_OBSOLETE))
        assertFalse("FU-11", ReplyFailure.canRetry(ReplyFailure.ENTRY_GONE))
        assertTrue(ReplyFailure.message(ReplyFailure.PLAN_MEAL_OBSOLETE).contains("Discard"))
        assertTrue(ReplyFailure.canRetry(ClaudeErrorReason.NETWORK))
        assertTrue(ReplyFailure.canRetry(null))
    }

    @Test
    fun `CL-12 request problems and app failures keep the detail line, transient failures do not`() {
        listOf(
            ClaudeErrorReason.GRAMMAR_TOO_LARGE, ClaudeErrorReason.PROMPT_TOO_LONG, ClaudeErrorReason.INVALID_TOOL_SCHEMA,
            ClaudeErrorReason.INVALID_REQUEST, ClaudeErrorReason.MODEL_NOT_FOUND, ClaudeErrorReason.OTHER,
        ).forEach { assertTrue(it, ReplyFailure.showsDetail(it)) }
        listOf(
            ClaudeErrorReason.AUTH, ClaudeErrorReason.RATE_LIMITED, ClaudeErrorReason.OVERLOADED, ClaudeErrorReason.NETWORK,
            ClaudeErrorReason.INTERRUPTED, ClaudeErrorReason.INSUFFICIENT_CREDITS, ReplyFailure.CUT_OFF, null,
        ).forEach { assertFalse(it.toString(), ReplyFailure.showsDetail(it)) }
    }
}
