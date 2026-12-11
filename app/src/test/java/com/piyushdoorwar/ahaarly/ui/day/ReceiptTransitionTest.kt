package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptTransitionTest {
    @Test fun LK_15_only_a_saved_proposal_crossfades() {
        assertTrue(animateReceiptChange(true, false, true, true))
        assertFalse(animateReceiptChange(true, false, false, true))
        assertFalse(animateReceiptChange(false, false, true, true))
        assertFalse(animateReceiptChange(true, true, true, true))
        assertFalse(animateReceiptChange(false, true, false, true))
    }

    @Test fun LK_15_respects_removed_animations() {
        assertFalse(animateReceiptChange(true, false, true, false))
        assertEquals(200, receiptMotionDuration(true))
        assertEquals(0, receiptMotionDuration(false))
    }

    @Test fun LK_15_receipt_sync_updates_keep_the_same_presentation_key() {
        val logged = ReceiptPresentation(emptyList(), emptyList(), true, false)
        val withAction = logged.copy(hasActions = true)
        assertTrue(logged.hasReceipt)
        assertTrue(logged.hasContent)
        assertEquals(logged.hasProposal, withAction.hasProposal)
        assertFalse(ReceiptPresentation(emptyList(), emptyList(), false, false).hasContent)
    }
}
