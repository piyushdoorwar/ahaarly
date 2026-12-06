package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.assertEquals
import org.junit.Test

class ScalingTest {
    @Test fun `CF-03 changing quantity scales unchanged nutrients and keeps manual input`() {
        val original = mapOf("kcal" to 100.0, "protein_g" to 3.0, "sodium" to 20.0)
        val edited = mapOf("kcal" to 100.0, "protein_g" to 9.0)
        assertEquals(mapOf("kcal" to 150.0, "protein_g" to 9.0), scaleValues(original, edited, 2.0, 3.0, true))
        assertEquals(edited, scaleValues(original, edited, 2.0, 3.0, false))
    }
}
