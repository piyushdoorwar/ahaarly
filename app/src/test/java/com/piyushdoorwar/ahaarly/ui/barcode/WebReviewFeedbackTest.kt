package com.piyushdoorwar.ahaarly.ui.barcode

import org.junit.Assert.*
import org.junit.Test

class WebReviewFeedbackTest {
    @Test fun `SC-07 LK-26 pending local and share saves do not claim remote success`() {
        val local = webReviewFeedback(true, true, true, true, WebSaveChoice.LOCAL, false)
        assertFalse(local.enabled)
        assertTrue(local.canShare)
        assertEquals("Saving on this device…", local.progress)
        val share = webReviewFeedback(true, true, true, true, WebSaveChoice.SHARE, true)
        assertFalse(share.enabled)
        assertEquals("Saving on this device before requesting catalog review…", share.progress)
        val retry = webReviewFeedback(true, true, true, true, null, false)
        assertTrue(retry.enabled)
        assertNull(retry.progress)
    }

    @Test fun `SC-07 disabled sharing explains why and preserves local save`() {
        val cases = listOf(
            webReviewFeedback(false, true, true, true, null, false),
            webReviewFeedback(true, false, true, true, null, false),
            webReviewFeedback(true, true, false, true, null, false),
            webReviewFeedback(true, true, true, false, null, false),
        )
        assertEquals(4, cases.map { it.unavailable }.distinct().size)
        cases.forEach { assertFalse(it.canShare); assertTrue(it.enabled); assertNotNull(it.unavailable) }
    }
}
