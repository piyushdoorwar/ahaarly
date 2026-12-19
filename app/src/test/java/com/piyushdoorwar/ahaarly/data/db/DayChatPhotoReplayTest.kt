package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.core.chat.PhotoReplay
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** CL-09c: a photo is sent with its own turn only; later requests replay its text record. Foods are invented. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class DayChatPhotoReplayTest {
    private lateinit var db: AhaarlyDatabase
    private lateinit var replay: DayChatReplay
    private lateinit var images: File

    @Before fun open() {
        val context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java).build()
        replay = DayChatReplay(db, db.dayDao(), PhotoStore(context)) { true }
        images = File(context.filesDir, "images/2026-12-10").apply { mkdirs() }
        listOf("breakfast-1.jpg", "breakfast-2.jpg", "dinner-1.jpg").forEach { File(images, it).writeBytes(byteArrayOf(1, 2, 3)) }
    }

    @After fun close() {
        db.close()
        images.parentFile?.deleteRecursively()
    }

    private fun message(id: String, role: String, content: String, photos: List<String>? = null) = ChatMessage(
        id = id, date = "2026-12-10", role = role, text = null, chat_id = "day:2026-12-10", created_at = 0,
        api_content = content, image_paths = photos?.let { list -> Json.encodeToString(list.map { "2026-12-10/$it" }) },
    )

    private fun blocks(message: String) = Json.parseToJsonElement(message).jsonObject.getValue("content").jsonArray.map { it.jsonObject }
    private fun JsonObject.type() = getValue("type").jsonPrimitive.content
    private fun JsonObject.text() = get("text")?.jsonPrimitive?.content

    @Test fun `CL-09c earlier photos replay as text markers and only the latest turn sends images`() = runBlocking {
        val history = listOf(
            message("u1", "user", """[{"type":"text","text":"Invented breakfast plate"}]""", listOf("breakfast-1.jpg", "breakfast-2.jpg")),
            message("a1", "assistant", """[{"type":"text","text":"From your photo: one bowl of invented lentils and two invented flatbreads."}]"""),
            message("u2", "user", """[{"type":"text","text":"Invented dinner"}]""", listOf("dinner-1.jpg")),
        )
        val sent = replay.replay(history, retention = 30).map { blocks(it.json) }

        val breakfast = sent[0]
        assertEquals("Invented breakfast plate", breakfast[0].text())
        assertEquals(listOf(PhotoReplay.EARLIER_PHOTO, PhotoReplay.EARLIER_PHOTO), breakfast.drop(1).map { it.text() })
        assertTrue(breakfast.none { it.type() == "image" })
        assertEquals("From your photo: one bowl of invented lentils and two invented flatbreads.", sent[1].single().text())

        val dinner = sent[2]
        assertEquals(listOf("text", "image", "text"), dinner.map { it.type() })
        assertEquals(PhotoReplay.READ_ONCE_NOTE, dinner.last().text())
    }

    @Test fun `CL-09c a text turn after a photo turn sends no image at all`() = runBlocking {
        val history = listOf(
            message("u1", "user", """[{"type":"text","text":"Invented snack"}]""", listOf("breakfast-1.jpg")),
            message("a1", "assistant", """[{"type":"text","text":"How many pieces did you have?"}]"""),
            message("u2", "user", """[{"type":"text","text":"Two"}]"""),
        )
        val sent = replay.replay(history, retention = 30).flatMap { blocks(it.json) }
        assertTrue(sent.none { it.type() == "image" })
        assertTrue(sent.none { it.text() == PhotoReplay.READ_ONCE_NOTE })
        assertEquals(1, sent.count { it.text() == PhotoReplay.EARLIER_PHOTO })
    }
}
