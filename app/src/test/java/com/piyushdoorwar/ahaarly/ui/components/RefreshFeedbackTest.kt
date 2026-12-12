package com.piyushdoorwar.ahaarly.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class RefreshFeedbackTest {
    @Test fun LK_19a_only_fast_refreshes_need_remaining_progress_time() {
        assertEquals(600L, refreshProgressRemainingMillis(0))
        assertEquals(450L, refreshProgressRemainingMillis(150))
        assertEquals(0L, refreshProgressRemainingMillis(600))
        assertEquals(0L, refreshProgressRemainingMillis(2000))
        assertEquals(600L, refreshProgressRemainingMillis(-1))
    }
}
