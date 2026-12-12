package com.piyushdoorwar.ahaarly.ui.settings

import org.junit.Assert.*
import org.junit.Test

class SettingsActionFeedbackTest {
    @Test fun `LK-27 profile validation gives a reason for every disabled target`() {
        fun reason(year: String = "", calories: String = "", protein: String = "", fluids: String = "", steps: String = "") =
            profileBlockReason(year, calories, protein, fluids, steps, 2026)
        assertNull(reason())
        assertTrue(reason(year = "1899")!!.contains("birth year"))
        assertTrue(reason(calories = "499")!!.contains("calories"))
        assertTrue(reason(protein = "1.5")!!.contains("protein"))
        assertTrue(reason(fluids = "0")!!.contains("fluid"))
        assertTrue(reason(steps = "2147483648")!!.contains("step"))
        assertNull(reason("2026", "500", "1", "1", "1"))
        assertNull(reason(" 1900 ", "10000", "1000", "1", "2147483647"))
    }
}
