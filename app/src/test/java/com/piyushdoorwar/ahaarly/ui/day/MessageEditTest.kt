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

    @Test fun `DC-20 FU-12 the strip is kept with the draft, alone too, and an older draft becomes one`() {
        val id = "01a2d28a-a58e-71a7-a9be-586a1c13da30"
        val change = com.piyushdoorwar.ahaarly.core.chat.ChangeReply(listOf(id), listOf("Invented pak"))
        assertFalse("the strip alone is not asked about", ChatDraft(change = change).holdsSomething)
        val directory = Files.createTempDirectory("attached-draft").toFile()
        try {
            DraftStore(directory).save(mapOf("day" to SavedDraft(change = change), "other" to SavedDraft("Tea")))
            val loaded = DraftStore(directory).load()
            assertEquals(change, loaded.getValue("day").change)
            assertNull(loaded.getValue("other").change)
        } finally { directory.deleteRecursively() }
        assertEquals(ChatDraft(text = "make it 2", change = change),
            ChatDraft(text = "Change the Invented pak: make it 2\n\nSelected entry reference(s): $id").withoutTypedReference())
        assertEquals(ChatDraft(text = "Tea"), ChatDraft(text = "Tea").withoutTypedReference())
    }

    @Test fun `FU-08 FU-10 the strip follows the log`() {
        val change = com.piyushdoorwar.ahaarly.core.chat.ChangeReply(listOf("a", "b"), listOf("Roti", "Dal"))
        assertNull(ComposerChange.of(null, emptyMap()))
        assertEquals(ComposerChange("Roti and 1 more"), ComposerChange.of(change, null))
        assertEquals(ComposerChange("Dal fry"), ComposerChange.of(change, mapOf("b" to "Dal fry")))
        assertEquals(ComposerChange("Roti and 1 more", change.goneReason), ComposerChange.of(change, emptyMap()))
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
