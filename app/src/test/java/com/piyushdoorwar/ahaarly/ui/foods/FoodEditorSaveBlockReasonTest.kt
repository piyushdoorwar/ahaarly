package com.piyushdoorwar.ahaarly.ui.foods

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FoodEditorSaveBlockReasonTest {
    @Test fun LK_27_save_gate_explains_the_actual_blocker() {
        assertEquals("Saving…", foodEditorSaveBlockReason(true, listOf("Name"), false))
        assertEquals("Check: Name, Reference portion",
            foodEditorSaveBlockReason(false, listOf("Name", "Reference portion"), true))
        assertEquals("Enter an equivalent in the requested measure.",
            foodEditorSaveBlockReason(false, emptyList(), false))
        assertNull(foodEditorSaveBlockReason(false, emptyList(), true))
    }
}
