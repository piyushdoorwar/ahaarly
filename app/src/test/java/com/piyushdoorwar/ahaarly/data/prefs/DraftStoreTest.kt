package com.piyushdoorwar.ahaarly.data.prefs

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftStoreTest {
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
