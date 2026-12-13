package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewSaveBlockReasonTest {
    private fun reason(saving: Boolean = false, enabled: Boolean = true, stale: Boolean = false,
        blocked: String? = null, count: Int = 1, nutrient: String? = null, drink: String? = null) =
        reviewSaveBlockReason(saving, enabled, stale, blocked, count, nutrient, drink)

    @Test fun `CF-11 LK-27 review gate explains invalid and unavailable states`() {
        assertNull(reason())
        assertTrue(reason(saving = true)!!.contains("Saving to Ahaarly"))
        assertTrue(reason(stale = true, enabled = false)!!.contains("changed"))
        assertEquals("Finish editing.", reason(enabled = false, blocked = "Finish editing."))
        assertTrue(reason(count = 0)!!.contains("Add an item"))
        assertEquals("Edit rice.", reason(nutrient = "Edit rice.", drink = "Check water."))
        assertEquals("Check water.", reason(drink = "Check water."))
    }
}
