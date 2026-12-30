package com.piyushdoorwar.ahaarly.ui

import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.ui.components.pickedDateText
import com.piyushdoorwar.ahaarly.ui.components.pickedTimeText
import com.piyushdoorwar.ahaarly.ui.day.DISCARDED_LINE
import com.piyushdoorwar.ahaarly.ui.day.DISCARD_UNDO_MS
import com.piyushdoorwar.ahaarly.ui.day.isDiscardedEstimate
import com.piyushdoorwar.ahaarly.ui.day.CHAT_DELETE_BODY
import com.piyushdoorwar.ahaarly.ui.day.CHAT_HAS_SAVED_ITEMS
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookRoundLk99Lk101Test {
    @Test fun `LK-99 a picked date shows the phone's day format with the year, never ISO`() {
        val shown = pickedDateText("2026-12-23")
        assertEquals(LocalDate.of(2026, 12, 23).format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault())), shown)
        assertFalse(shown.contains("2026-12-23"))
        assertEquals("not a date", pickedDateText("not a date"))
    }

    @Test fun `LK-99 a picked time follows the 12 or 24-hour setting and an empty one says so`() {
        assertEquals("14:05", pickedTimeText("14:05", is24Hour = true, emptyText = "Now"))
        assertTrue(pickedTimeText("14:05", is24Hour = false, emptyText = "Now").startsWith("2:05"))
        assertEquals("Now", pickedTimeText("", is24Hour = true, emptyText = "Now"))
        assertEquals("Not set", pickedTimeText("  ", is24Hour = false, emptyText = "Not set"))
    }

    @Test fun `LK-101 a discarded estimate can be brought back for five seconds`() {
        assertEquals(5_000L, DISCARD_UNDO_MS)
        assertEquals("Estimate discarded", DISCARDED_LINE)
    }

    @Test fun `LK-101 a reply with no words stays in the thread once its estimate is discarded`() {
        val reply = ChatMessage("m", "2026-01-01", "assistant", text = null, api_content = "[]", created_at = 0)
        assertFalse(reply.isDiscardedEstimate())
        assertTrue(reply.copy(proposal_resolution = "user_discarded").isDiscardedEstimate())
    }

    @Test fun `LK-102 Delete chat explains both outcomes`() {
        assertTrue(CHAT_DELETE_BODY.contains("can't be undone"))
        assertTrue(CHAT_HAS_SAVED_ITEMS.startsWith("This chat has saved food or drinks, so it stays."))
    }
}
