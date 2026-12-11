package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class PendingSendTest {
    @Test fun LK_19_preview_is_visible_immediately_only_in_the_origin_chat() {
        val pending = PendingSend("new", "day", ChatDraft("Lunch"), true)
        assertTrue(pending.visibleIn("day", listOf("older")))
        assertFalse(pending.visibleIn("another", emptyList()))
        assertEquals("Lunch", pending.draft.text)
    }

    @Test fun LK_19_persisted_turn_replaces_preview_without_duplicates() {
        val pending = PendingSend("new", "day", ChatDraft("Lunch"), true)
        assertFalse(pending.visibleIn("day", listOf("older", "new")))
    }
}
