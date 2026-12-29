package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.prefs.DraftStore
import com.piyushdoorwar.ahaarly.data.prefs.SavedDraft
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageEditTest {
    private val photo = File("invented-lunch.jpg")

    @Test fun `FU-07 the text and the kept photos of a sent message become the draft`() {
        val draft = editedDraft("2 rotis and dal", listOf(photo), unanswered = null)
        assertEquals("2 rotis and dal", draft.text)
        assertEquals(listOf(photo), draft.photos)
        assertNull("an answered message is never replaced", draft.replaces)
    }

    @Test fun `FU-07 any text or photo in the composer is a draft that is asked about`() {
        assertFalse(ChatDraft().holdsSomething)
        assertFalse(ChatDraft(text = "  ").holdsSomething)
        assertTrue(ChatDraft(text = "Tea").holdsSomething)
        assertTrue(ChatDraft(photos = listOf(photo)).holdsSomething)
        assertTrue(ChatDraft(remainingPhotos = listOf(photo)).holdsSomething)
    }

    @Test fun `FR-07 the draft remembers the message it corrects, also after a restart`() {
        val directory = Files.createTempDirectory("edited-draft").toFile()
        try {
            val draft = editedDraft("2 rotis", emptyList(), unanswered = "failed-1")
            assertEquals("failed-1", draft.replaces)
            DraftStore(directory).save(mapOf("day" to SavedDraft(draft.text, replaces = draft.replaces)))
            assertEquals("failed-1", DraftStore(directory).load().getValue("day").replaces)
        } finally { directory.deleteRecursively() }
    }

    @Test fun `FR-07 an emptied composer no longer replaces the old message`() {
        val draft = editedDraft("2 rotis", emptyList(), unanswered = "failed-1")
        assertEquals("failed-1", draft.copy(text = "3 rotis").keepingReplaced().replaces)
        assertNull(draft.copy(text = "").keepingReplaced().replaces)
        assertNull("the next product of the same photos is a new message",
            draft.copy(remainingPhotos = listOf(photo)).afterCommitted()?.replaces)
    }
}
