package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import com.piyushdoorwar.ahaarly.data.db.STOPPED_REPLY
import com.piyushdoorwar.ahaarly.data.db.stoppedText
import com.piyushdoorwar.ahaarly.ui.day.ChatAction
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class StopReplyTest {
    @Test fun `SR-01 stop only enabled for durable active replies`() {
        assertFalse(ChatAction().canStopReply)
        assertFalse(ChatAction(busy = true, sending = true).canStopReply)
        assertFalse(ChatAction(busy = true, turnId = "fixture").canStopReply)
        assertTrue(ChatAction(busy = true, sending = true, turnId = "fixture").canStopReply)
    }

    @Test fun `SR-02 partial text round trips as display metadata not a tool result`() {
        val partial = "Invented partial reply\n"
        val row = ChatActionRow("stopped:fixture", "fixture", STOPPED_REPLY, Json.encodeToString(partial), "shown")
        assertEquals(partial, row.stoppedText())
        assertNull(row.copy(type = "save_food").stoppedText())
        assertNull(row.copy(payload = "broken").stoppedText())
        assertEquals(partial, UserStoppedReply(partial).partial)
        assertEquals("Stopped", ReplyFailure.message(ReplyFailure.STOPPED))
    }
}
