package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChoiceSendReasonTest {
    @Test fun `LK-27 SK-43 choice Send explains the selection requirement`() {
        assertEquals("Select an option to continue.", choiceSendReason(true, false, false))
        assertEquals("Select at least one option.", choiceSendReason(true, true, false))
        assertNull(choiceSendReason(true, false, true))
        assertNull(choiceSendReason(true, true, true))
    }

    @Test fun `LK-27 SK-43 pending action keeps Send off even with a selection`() {
        for (multi in listOf(false, true))
            for (selected in listOf(false, true))
                assertEquals("Wait for the current action to finish.", choiceSendReason(false, multi, selected))
    }
}
