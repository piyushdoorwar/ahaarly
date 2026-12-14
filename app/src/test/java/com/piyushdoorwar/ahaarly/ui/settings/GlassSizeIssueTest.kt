package com.piyushdoorwar.ahaarly.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlassSizeIssueTest {
    @Test fun `LK-27 custom glass size names why Save is off`() {
        for (text in listOf("", "abc", "0", "-50", "100001", "NaN", "Infinity"))
            assertEquals(text, GLASS_SIZE_ISSUE, glassSizeIssue(glassSizeInput(text)))
    }

    @Test fun `LK-27 custom glass size accepts values within the drink limits`() {
        assertNull(glassSizeIssue(glassSizeInput("330")))
        assertNull(glassSizeIssue(glassSizeInput(" 237,5 ")))
        assertEquals(237.5, glassSizeInput("237,5")!!, 1e-9)
        assertNull(glassSizeIssue(glassSizeInput("100000")))
    }
}
