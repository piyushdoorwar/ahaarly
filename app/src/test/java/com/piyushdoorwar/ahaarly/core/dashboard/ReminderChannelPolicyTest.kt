package com.piyushdoorwar.ahaarly.core.dashboard

import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderChannelPolicyTest {
    @Test fun `DX-41 a new install gets the chime at default importance`() {
        assertEquals(ReminderChannelSetup(3, chime = true), ReminderChannelPolicy.carryOver(null, false))
    }

    @Test fun `DX-41 a silenced old channel stays silent`() {
        assertEquals(ReminderChannelSetup(3, chime = false), ReminderChannelPolicy.carryOver(3, false))
    }

    @Test fun `DX-41 a lowered or blocked old channel keeps its importance`() {
        assertEquals(ReminderChannelSetup(2, chime = true), ReminderChannelPolicy.carryOver(2, true))
        assertEquals(ReminderChannelSetup(0, chime = true), ReminderChannelPolicy.carryOver(0, true))
    }
}
