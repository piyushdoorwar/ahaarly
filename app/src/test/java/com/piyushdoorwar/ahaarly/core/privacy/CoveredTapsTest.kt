package com.piyushdoorwar.ahaarly.core.privacy

import org.junit.Assert.assertEquals
import org.junit.Test

class CoveredTapsTest {
    private val taps = CoveredTaps()
    private fun tap(vararg covered: Boolean) = covered.mapIndexed { index, now -> taps.verdict(starts = index == 0, covered = now) }

    @Test fun `SEC-16 a covered tap reaches nothing, not even when the cover leaves before the finger does`() {
        assertEquals(List(3) { TouchVerdict.DROP }, tap(true, true, false))
        assertEquals("the next tap is free again", List(2) { TouchVerdict.PASS }, tap(false, false))
    }

    @Test fun `SEC-16 a cover that appears during a tap cancels it once`() {
        assertEquals(listOf(TouchVerdict.PASS, TouchVerdict.CANCEL, TouchVerdict.DROP, TouchVerdict.DROP), tap(false, true, true, false))
    }
}
