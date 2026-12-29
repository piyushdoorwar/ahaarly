package com.piyushdoorwar.ahaarly.data.erase

import com.piyushdoorwar.ahaarly.ui.settings.EraseCounts
import com.piyushdoorwar.ahaarly.ui.settings.eraseBlockReason
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneEraserTest {
    private val data = Files.createTempDirectory("erase").toFile()
    private val marker = File(data, "no_backup/erase-this-phone")
    private val steps = mutableListOf<String>()
    private var allowed = true

    private fun eraser() = PhoneEraser(marker,
        clearStorage = { steps += "clear"; allowed },
        endApp = { steps += "end" },
        byHand = { steps += "by hand"; PhoneEraser.deleteAll(data, keep = marker) },
        goodbyeMillis = 50)

    @After fun clean() { data.deleteRecursively() }

    @Test fun `ST-29 the phone leaves first, then everything goes, whatever the goodbyes do`() = runBlocking {
        eraser().erase(listOf(
            { assertTrue("marked before anything else", marker.exists()); steps += "drive"; throw IOException("offline") },
            { steps += "session"; awaitCancellation() },
        ))
        assertEquals(listOf("drive", "session", "clear"), steps)
    }

    @Test fun `ST-29 an interrupted erase finishes at the next start, before anything opens`() {
        assertFalse("an ordinary start erases nothing", eraser().finishAtStart())
        assertEquals(emptyList<String>(), steps)
        marker.parentFile!!.mkdirs(); marker.writeText("erase")
        assertTrue(eraser().finishAtStart())
        assertEquals(listOf("clear", "end"), steps)
    }

    @Test fun `ST-29 where Android refuses, the next start deletes the old library by hand, once`() = runBlocking {
        for (path in listOf("databases/ahaarly.db", "databases/ahaarly.db-wal", "files/images/2026-12-10/a.jpg", "files/datastore/settings.preferences_pb",
            "files/chat-drafts.json", "shared_prefs/ahaarly_moments.xml", "cache/telemetry/queue", "no_backup/restore-undo", "no_backup/androidx.work.workdb"))
            File(data, path).apply { parentFile!!.mkdirs(); writeText("invented") }
        allowed = false
        eraser().erase(emptyList())
        assertEquals(listOf("clear", "end"), steps)
        assertTrue(eraser().finishAtStart())
        assertEquals(listOf("androidx.work.workdb"), data.walkTopDown().filter(File::isFile).map(File::getName).toList())
        assertFalse("the start after that is an ordinary one", eraser().finishAtStart())
    }

    @Test fun `ST-29 the page counts what goes and what would be lost`() {
        assertEquals("214 foods, 1 drink, 48 chats, 120 photos, your profile and settings", EraseCounts(214, 1, 48, 0, 120, 0).list)
        assertNull(EraseCounts(1, 0, 0, 0, 0, 0).unsaved)
        assertEquals("1 entry is not in Health Connect and will be lost.", EraseCounts(1, 0, 0, 0, 0, 1).unsaved)
        assertEquals("3 entries are not in Health Connect and will be lost.", EraseCounts(4, 0, 0, 0, 0, 3).unsaved)
    }

    @Test fun `ST-29 each running thing and the missing tick keep Erase data off with a reason`() {
        assertEquals("Wait for the reply to finish.", eraseBlockReason(true, true, true, true, false))
        assertEquals("Wait for the save to finish.", eraseBlockReason(false, true, false, false, true))
        assertEquals("Wait for the backup operation to finish.", eraseBlockReason(false, false, true, false, true))
        assertEquals("Wait for your purchase to finish.", eraseBlockReason(false, false, false, true, true))
        assertEquals("Tick the box to turn this on.", eraseBlockReason(false, false, false, false, false))
        assertNull(eraseBlockReason(false, false, false, false, true))
    }
}
