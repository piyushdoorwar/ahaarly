package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** LK-102: Delete chat removes a chat with only messages and proposals, and keeps one with saved items. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class DeleteChatLk102Test {
    private lateinit var db: AhaarlyDatabase
    private lateinit var dao: DayDao
    private lateinit var chat: DayChatRepository

    @Before fun open() {
        val context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java).build()
        dao = db.dayDao()
        val claude = ClaudeService(loadTool = { File("src/main/assets/$it.json").readText() },
            connect = { t, p -> ClaudeService.client(t, p, "http://127.0.0.1:9") })
        chat = DayChatRepository(db, PhotoStore(context), claude, HealthConnectGateway(context))
    }

    @After fun close() { db.close() }

    private suspend fun seed(chatId: String, foodStatus: String?, drinkStatus: String? = null) {
        dao.insertConversation(Conversation(chatId, null, 1, 1, "Invented snack chat"))
        dao.insert(ChatMessage("$chatId-u", "2026-12-20", "user", "I had invented puffs", api_content = "[]", created_at = 1, chat_id = chatId))
        dao.insert(ChatMessage("$chatId-a", "2026-12-20", "assistant", "Here is an estimate", api_content = "[]", created_at = 2, chat_id = chatId))
        dao.insertAction(ChatActionRow("$chatId-action", "$chatId-a", "invented_marker", "{}"))
        if (foodStatus != null) dao.insertEntries(listOf(FoodEntry(id = "$chatId-food", date = "2026-12-20", eaten_at = 1,
            eaten_at_offset = 0, meal_type = "snack", name = "Invented puffs", brand = null, quantity = 30.0, unit = "g",
            kcal = 120.0, protein_g = 2.0, carbs_g = 20.0, fat_g = 4.0, fiber_g = null, nutrients = "{}", confidence = "high",
            note = null, proposal_message_id = "$chatId-a", created_at = 1, updated_at = 1, status = foodStatus)))
        if (drinkStatus != null) db.drinkDao().insert(DrinkEntry("$chatId-drink", "2026-12-20", 1, 0, "Water", true, 250.0,
            proposalMessageId = "$chatId-a", status = drinkStatus))
    }

    @Test fun `LK-102 a chat with only messages and a proposal is deleted with its actions and proposal`() = runBlocking {
        seed("c1", foodStatus = "proposed", drinkStatus = "proposed")
        seed("keep", foodStatus = null)
        assertTrue(chat.chatDeletable("c1"))
        assertTrue(chat.deleteChat("c1"))
        assertNull(dao.conversation("c1"))
        assertTrue(dao.messages("c1").isEmpty())
        val backup = db.backupDao()
        assertTrue(backup.entries().none { it.id == "c1-food" })
        assertTrue(backup.actions().none { it.message_id == "c1-a" })
        assertTrue(db.drinkDao().all().none { it.id == "c1-drink" })
        // another chat is untouched
        assertEquals(2, dao.messages("keep").size)
        assertTrue(backup.actions().any { it.message_id == "keep-a" })
    }

    @Test fun `LK-102 a chat with saved food stays as it was`() = runBlocking {
        seed("c2", foodStatus = "synced")
        assertFalse(chat.chatDeletable("c2"))
        assertFalse(chat.deleteChat("c2"))
        assertEquals(2, dao.messages("c2").size)
        assertTrue(db.backupDao().entries().any { it.id == "c2-food" })
    }

    @Test fun `LK-102 a chat with a saved drink stays as it was`() = runBlocking {
        seed("c3", foodStatus = null, drinkStatus = "local")
        assertFalse(chat.deleteChat("c3"))
        assertEquals(2, dao.messages("c3").size)
    }
}
