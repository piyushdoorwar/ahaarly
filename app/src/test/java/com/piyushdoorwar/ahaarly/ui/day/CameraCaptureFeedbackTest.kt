package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.*
import org.junit.Test

class CameraCaptureFeedbackTest {
    @Test fun `DC-10 LK-27 initialization explains disabled capture`() {
        val starting = cameraCaptureFeedback(false, false, null)
        assertFalse(starting.enabled)
        assertEquals("Starting camera…", starting.reason)
        val ready = cameraCaptureFeedback(true, false, null)
        assertTrue(ready.enabled)
        assertEquals("Capture photo", ready.label)
        assertNull(ready.reason)
    }

    @Test fun `DC-10 LK-26 capture locks duplicates and known failure offers retry`() {
        for (ready in listOf(false, true)) {
            val pending = cameraCaptureFeedback(ready, true, null)
            assertFalse(pending.enabled)
            assertEquals("Taking photo…", pending.label)
        }
        val failed = cameraCaptureFeedback(true, false, "Couldn't take the photo. Try again.")
        assertTrue(failed.enabled)
        assertEquals("Retry capture", failed.label)
        assertEquals("Couldn't take the photo. Try again.", failed.reason)
    }
}
