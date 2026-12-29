package com.piyushdoorwar.ahaarly.ui

import com.piyushdoorwar.ahaarly.ui.day.composerTextEditable
import com.piyushdoorwar.ahaarly.ui.foods.editorSnapshot
import com.piyushdoorwar.ahaarly.ui.foods.hasUnsavedEdits
import com.piyushdoorwar.ahaarly.ui.foods.noFoodMatch
import com.piyushdoorwar.ahaarly.ui.plan.removedNotice
import com.piyushdoorwar.ahaarly.ui.settings.USAGE_EMPTY_HINT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookRoundLk91Lk98Test {
    @Test fun `LK-98 the composer text stays editable while a reply runs after my message is committed`() {
        assertTrue(composerTextEditable(busy = false, replyRunning = false, sendPending = false))
        assertTrue(composerTextEditable(busy = true, replyRunning = true, sendPending = false))
        assertFalse(composerTextEditable(busy = true, replyRunning = true, sendPending = true))
        assertFalse(composerTextEditable(busy = true, replyRunning = false, sendPending = false))
    }

    @Test fun `LK-91 the food editor asks only after a change`() {
        val opened = editorSnapshot("Dal", "", "", "", "100", "g", "", "", "", null, null, mapOf("kcal" to "120")).toString()
        assertFalse(hasUnsavedEdits(opened, editorSnapshot("Dal", "", "", "", "100", "g", "", "", "", null, null, mapOf("kcal" to "120"))))
        assertTrue(hasUnsavedEdits(opened, editorSnapshot("Dal", "", "", "", "100", "g", "", "", "", null, null, mapOf("kcal" to "150"))))
        assertTrue(hasUnsavedEdits(opened, editorSnapshot("Dal tadka", "", "", "", "100", "g", "", "", "", null, null, mapOf("kcal" to "120"))))
    }

    @Test fun `LK-91 a removed plan item is named in the Undo line`() {
        assertEquals("Removed Poha", removedNotice("Poha"))
        assertEquals("Removed item", removedNotice("  "))
    }

    @Test fun `LK-94 a My Foods search with no match says what to do next`() {
        assertEquals("No saved food matches \u201cragi\u201d. Tap + to add it.", noFoodMatch(" ragi "))
        assertEquals("They appear here after you chat.", USAGE_EMPTY_HINT)
    }
}
