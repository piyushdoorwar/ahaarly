package com.piyushdoorwar.ahaarly.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class ContentMotionTest {
    @Test fun `LK-68 the first five proposal rows fade in 30ms apart and later rows come with the fifth`() {
        assertEquals(listOf(0, 30, 60, 90, 120, 120, 120), (0..6).map { staggerDelay(it, 30, 5) })
    }

    @Test fun `LK-72 the picker's visible rows fade in 20ms apart, at most eight`() {
        assertEquals(140, staggerDelay(7, 20, 8))
        assertEquals(140, staggerDelay(12, 20, 8))
    }
}
