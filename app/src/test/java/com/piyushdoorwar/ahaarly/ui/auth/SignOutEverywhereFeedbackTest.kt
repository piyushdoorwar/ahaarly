package com.piyushdoorwar.ahaarly.ui.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignOutEverywhereFeedbackTest {
    @Test fun `GA-13 it asks first, sends once and can't be closed while it runs`() {
        val idle = SignOutEverywhereFeedback()
        assertEquals("no request without the question", idle, idle.start())
        val running = idle.open().start()
        assertTrue(running.busy)
        assertEquals(running, running.start())
        assertEquals(running, running.dismiss())
    }

    @Test fun `GA-13 a failure keeps the question open with a reason and a retry`() {
        val failed = SignOutEverywhereFeedback().open().start().fail()
        assertTrue(failed.dialogOpen && !failed.busy)
        assertEquals("Couldn't sign out your phones. Check your connection and try again.", failed.error)
        assertEquals(null, failed.start().error)
        assertEquals("Wait", SignOutEverywhereFeedback().open().start().fail("Wait").error)
    }

    @Test fun `GA-13 only a refused session also signs this phone out`() {
        assertTrue(SignOutEverywhereFeedback.signsOutHere(401))
        for (status in listOf(429, 500, 503)) assertFalse(SignOutEverywhereFeedback.signsOutHere(status))
    }
}
