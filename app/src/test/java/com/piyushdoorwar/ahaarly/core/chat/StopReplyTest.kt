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
        val active = ChatAction(busy = true, sending = true, turnId = "fixture")
        assertTrue(active.canStopReply)
        assertFalse(active.stoppingReply().canStopReply)
        assertEquals("", active.stoppingReply().stoppedPartial)
    }

    @Test fun `SR-02 SR-03 partial text round trips as display metadata never sent as a tool result`() {
        val partial = "Invented partial reply\n"
        val row = ChatActionRow("stopped:fixture", "fixture", STOPPED_REPLY, Json.encodeToString(partial), "shown")
        assertEquals(partial, row.stoppedText())
        assertNull(row.copy(type = "save_food").stoppedText())
        assertNull(row.copy(payload = "broken").stoppedText())
        val stopping = ChatAction(replyText = partial).stoppingReply()
        assertEquals(partial, stopping.copy(replyText = "Late stream update").stoppedPartial)
        assertEquals("Stopped", ReplyFailure.message(ReplyFailure.STOPPED))
    }

    @Test fun `CL-26 the turn limit ends a reply as interrupted and keeps its text`() {
        val active = ChatAction(busy = true, sending = true, turnId = "fixture", replyText = "Invented partial")
        val ended = active.stoppingReply("interrupted")
        assertEquals("interrupted", ended.stopReason)
        assertEquals("Invented partial", ended.stoppedPartial)
        assertEquals(ReplyFailure.STOPPED, active.stoppingReply().stopReason)
        // SR-02: once a commit has begun, neither Stop nor the limit applies.
        assertFalse(active.copy(sending = false).canStopReply)
    }

    @Test fun `CL-26 a turn waits quietly only with no text and no named step`() {
        val active = ChatAction(busy = true, sending = true, turnId = "fixture")
        assertTrue(active.waitingQuietly)
        assertFalse(active.copy(replyText = "Invented").waitingQuietly)
        assertFalse(active.copy(status = "Checking My Foods…").waitingQuietly)
        assertFalse(active.copy(turnId = null).waitingQuietly)
    }
}
