package com.piyushdoorwar.ahaarly.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class CutleryTest {
    @Test fun `LK-61 a wisp is gone at both ends of its rise and full half way`() {
        assertEquals(0f, wisp(0f).alpha, 0.001f)
        assertEquals(0f, wisp(1f).alpha, 0.001f)
        assertEquals(1f, wisp(0.5f).alpha, 0.001f)
    }

    @Test fun `LK-61 each whole step is a position and the round ends where it began`() {
        CutleryPositions.forEachIndexed { index, pose -> assertEquals(pose, cutleryPoses(index.toFloat())) }
        assertEquals(CutleryPositions.first(), cutleryPoses(CutleryPositions.size.toFloat()))
    }
}
