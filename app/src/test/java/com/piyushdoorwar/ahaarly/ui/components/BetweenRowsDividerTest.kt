package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import org.junit.Assert.assertEquals
import org.junit.Test

class BetweenRowsDividerTest {
    @Test fun `LK-34 only internal row boundaries exist`() {
        for (count in 0..6) {
            val boundaries = (0 until count).filter(::listRowDividerBefore)
            assertEquals((1 until count).toList(), boundaries)
            assertEquals((count - 1).coerceAtLeast(0), boundaries.size)
        }
    }

    @Test fun `LK-34 icon led row divider starts at text`() {
        assertEquals(32.dp, listRowTextInset(20.dp, AhaarlySpacing.m))
        assertEquals(40.dp, AhaarlySpacing.m + listRowTextInset(20.dp, AhaarlySpacing.s))
    }
}
