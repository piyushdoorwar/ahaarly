package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoReplayTest {
    private val image = { index: Int -> buildJsonObject { put("type", "image"); put("index", index) } }

    @Test fun `CL-09c the latest turn keeps its images and gets the read-once note`() {
        val blocks = PhotoReplay.images(latest = true, present = listOf(true, true), image = image)
        assertEquals(listOf("image", "image"), blocks.map { it.getValue("type").jsonPrimitive.content })
        val note = PhotoReplay.note(latest = true, present = listOf(true, true)).single()
        assertEquals(PhotoReplay.READ_ONCE_NOTE, note.getValue("text").jsonPrimitive.content)
    }

    @Test fun `CL-09c an earlier turn replays each photo as a text marker and no note`() {
        val blocks = PhotoReplay.images(latest = false, present = listOf(true, true, false), image = { error("no image bytes") })
        assertEquals(listOf(PhotoReplay.EARLIER_PHOTO, PhotoReplay.EARLIER_PHOTO, "[photo removed]"),
            blocks.map { it.getValue("text").jsonPrimitive.content })
        assertTrue(PhotoReplay.note(latest = false, present = listOf(true)).isEmpty())
    }

    @Test fun `CL-09c a latest turn without photos gets no note`() {
        assertTrue(PhotoReplay.note(latest = true, present = emptyList()).isEmpty())
        assertTrue(PhotoReplay.note(latest = true, present = listOf(false)).isEmpty())
    }
}
