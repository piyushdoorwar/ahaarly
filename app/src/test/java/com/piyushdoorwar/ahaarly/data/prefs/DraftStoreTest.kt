package com.piyushdoorwar.ahaarly.data.prefs

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftStoreTest {
    @Test
    fun `RSI-06 independent evidence remains staged after restart and subsequent text is not copied`() {
        val dir = Files.createTempDirectory("product-drafts").toFile()
        try {
            val first = dir.resolve("first.jpg")
            val second = dir.resolve("second.jpg")
            val unassigned = dir.resolve("unassigned.jpg")
            val draft = com.piyushdoorwar.ahaarly.ui.day.ChatDraft("First product 20 g", listOf(first, second, unassigned), true)
            val selected = draft.selectEvidence(listOf(0))
            assertEquals(listOf(first), selected.photos)
            assertEquals(listOf(second, unassigned), selected.remainingPhotos)
            assertEquals("", selected.text)
            assertEquals(draft.text, selected.referenceText)
            assertEquals(draft.photos, selected.restoreEvidence().photos)
            assertEquals("", selected.restoreEvidence().text)
            assertEquals(draft.text, selected.restoreEvidence().referenceText)
            DraftStore(dir).save(mapOf("chat-a" to SavedDraft(selected.text,
                selected.photos.map { it.name }, selected.dictated, selected.remainingPhotos.map { it.name }, selected.referenceText)))
            val restored = DraftStore(dir).load().getValue("chat-a")
            assertEquals(listOf("second.jpg", "unassigned.jpg"), restored.remainingPhotos)
            assertEquals(draft.text, restored.referenceText)
            assertEquals("", restored.text)
            val next = requireNotNull(selected.afterCommitted())
            assertEquals("", next.text)
            assertEquals(draft.text, next.referenceText)
            assertEquals(listOf(second, unassigned), next.photos)
            assertTrue(!next.dictated && next.remainingPhotos.isEmpty())
            assertEquals(null, next.afterCommitted())
            DraftStore(dir).save(mapOf("remaining-only" to SavedDraft(remainingPhotos = listOf("second.jpg"))))
            assertEquals(listOf("second.jpg"), DraftStore(dir).load().getValue("remaining-only").remainingPhotos)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun `DC-17 drafts survive a new store instance and empty drafts are dropped`() {
        val dir = Files.createTempDirectory("drafts").toFile()
        val store = DraftStore(dir)
        store.save(mapOf(
            "chat-a" to SavedDraft("Two invented rotis", listOf("photo-1.jpg"), dictated = true),
            "chat-b" to SavedDraft(""),
        ))
        val loaded = DraftStore(dir).load()
        assertEquals(setOf("chat-a"), loaded.keys)
        assertEquals(listOf("photo-1.jpg"), loaded.getValue("chat-a").photos)
        assertTrue(loaded.getValue("chat-a").dictated)
        store.save(emptyMap())
        assertTrue(DraftStore(dir).load().isEmpty())
        dir.deleteRecursively()
    }

    @Test
    fun `DC-17 an unreadable draft file loads as no drafts`() {
        val dir = Files.createTempDirectory("drafts").toFile()
        dir.resolve("chat-drafts.json").writeText("{not json")
        assertTrue(DraftStore(dir).load().isEmpty())
        dir.deleteRecursively()
    }
}
