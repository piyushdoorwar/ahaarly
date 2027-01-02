package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComposerSendReasonTest {
    @Test fun `LK-27 Send is available only with content and no action or dictation`() {
        assertNull(composerSendReason(true, false, true))
        assertEquals("FU-10", "Gone.", composerSendReason(true, false, true, gone = "Gone."))
        assertEquals("Type a message or attach a photo.", composerSendReason(true, false, false))
        assertEquals("Finish or cancel dictation to send.", composerSendReason(true, true, true))
        assertEquals("Finish or cancel dictation to send.", composerSendReason(true, true, false))
        for (listening in listOf(false, true))
            for (content in listOf(false, true))
                assertEquals("Wait for the current action to finish.", composerSendReason(false, listening, content))
    }

    @Test fun `LK-27 empty and stoppable reply controls remain mic and Stop`() {
        assertEquals(ComposerControl.MIC, composerControl(false, false))
        assertEquals(ComposerControl.SEND, composerControl(true, false))
        assertEquals(ComposerControl.STOP, composerControl(true, true))
        assertEquals(ComposerControl.STOP, composerControl(false, true))
    }
}
