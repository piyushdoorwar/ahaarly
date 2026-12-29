package com.piyushdoorwar.ahaarly.core.format

import org.junit.Assert.assertEquals
import org.junit.Test

class ShownMacrosTest {
    @Test fun `DX-20 nutrients are words and zero is left out`() {
        assertEquals("4.5 g protein \u00b7 20 g carbs \u00b7 2 g fiber", Spoken.shownMacros(4.5, 20.0, 0.0, 2.0))
        assertEquals("", Spoken.shownMacros(0.0, 0.0, 0.0, null))
        assertEquals("1 g fat \u00b7 +5 more", Spoken.shownMacros(0.0, Double.NaN, 1.0, null, 5))
        assertEquals("a value that rounds to zero is zero", "", Spoken.shownMacros(0.001, 0.0, 0.0, null))
    }
}
