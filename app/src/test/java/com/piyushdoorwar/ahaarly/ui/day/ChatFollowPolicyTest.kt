package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.*
import org.junit.Test

class ChatFollowPolicyTest {
    @Test fun `CS-01 growth never changes follow and manual history scroll pauses it`() {
        assertTrue(chatFollowAfterScroll(true, false, false))
        assertFalse(chatFollowAfterScroll(true, true, false))
        assertFalse(chatFollowAfterScroll(false, false, false))
        assertFalse(chatFollowAfterScroll(true, true, true))
        assertTrue(chatFollowAfterScroll(false, false, true))
    }

    @Test fun `CS-01 jump control only appears for paused history with content below and an active surface`() {
        for (following in listOf(true, false)) for (canScrollForward in listOf(true, false)) for (active in listOf(true, false)) {
            assertEquals(!following && canScrollForward && active, showJumpToLatest(following, canScrollForward, active))
        }
    }
}
