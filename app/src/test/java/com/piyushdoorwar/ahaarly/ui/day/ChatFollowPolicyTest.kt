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
    @Test fun `DC-07a initial index points at the end anchor before layout, including status rows`() {
        assertEquals(0, chatInitialListIndex(0, false, false, -1))
        assertEquals(40, chatInitialListIndex(40, false, false, -1))
        assertEquals(42, chatInitialListIndex(40, true, true, -1))
        assertEquals(2, chatInitialListIndex(0, false, true, -1))
        assertEquals(2, chatInitialListIndex(0, true, true, -1))
        assertEquals(7, chatInitialListIndex(40, true, true, 7))
    }
}
