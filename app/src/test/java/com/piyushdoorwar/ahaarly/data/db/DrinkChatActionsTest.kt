package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.core.chat.RequestedAction
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** SK-67, SK-68: drinks named from chat, on a real database. Drinks and foods are invented. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class DrinkChatActionsTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AhaarlyDatabase::class.java).build()
    private val actions = ChatActions(db.dayDao(), db.drinkDao())
    private val day = LocalDate.parse("2026-12-10")

    @After fun close() = db.close()

    private fun drink(id: String, label: String = "Water", ml: Double = 250.0, time: String = "14:00", food: String? = null, message: String? = null) =
        DrinkEntry(id, "$day", Instant.parse("${day}T$time:00Z").toEpochMilli(), 0, label, label == "Water", ml, food, message)
            .also { runBlocking { db.drinkDao().insert(it) } }

    private fun food(id: String, name: String) = FoodEntry(id, "$day", Instant.parse("${day}T13:00:00Z").toEpochMilli(), 0, "lunch", name, null,
        1.0, "can", 140.0, 0.0, 35.0, 0.0, null, "{}", "high", null, status = "synced", proposal_message_id = null, created_at = 0, updated_at = 0)
        .also { runBlocking { db.dayDao().insertEntries(listOf(it)) } }

    private fun ask(request: RequestedAction, history: List<ChatMessage> = emptyList()): Pair<ChatActionRow, ActionDetails> = runBlocking {
        val row = actions.resolve(request, history, "reply", day)
        row to Json.decodeFromString<ActionDetails>(row.payload)
    }

    @Test fun `SK-68 the new volume opens the editor for exactly that drink`() {
        drink("w1"); drink("w2", time = "15:00")
        val (row, details) = ask(RequestedAction("edit_drink", entry_id = "w1", volume_ml = 500.0))
        assertEquals("edit_drink", row.type)
        assertEquals("w1", details.targets.single().id)
        assertEquals(500.0, details.drinkChange?.volumeMl)
        assertEquals("250 mL, 14:00", details.drinkChange?.was)
        assertEquals("nothing is written before Save", 250.0, runBlocking { db.drinkDao().entry("w1") }?.volumeMl)
    }

    @Test fun `SK-68 a linked drink keeps its food's time`() {
        food("f", "Invented cola"); drink("c", "Invented cola", 330.0, "13:00", food = "f")
        assertTrue(ask(RequestedAction("edit_drink", entry_id = "c", volume_ml = 250.0)).second.drinkChange!!.volumeOnly)
        val (row, details) = ask(RequestedAction("edit_drink", entry_id = "c", consumed_at_local = "12:00"))
        assertEquals("unresolved", row.type)
        assertTrue(details.text!!.contains("follow its food"))
    }

    @Test fun `SK-68 SK-20 an unknown or ambiguous drink is asked about with its candidates`() {
        drink("w1"); drink("w2", time = "15:00")
        for (request in listOf(RequestedAction("edit_drink", entry_id = "gone", volume_ml = 500.0),
            RequestedAction("edit_drink", query = "water", volume_ml = 500.0))) {
            val (row, details) = ask(request)
            assertEquals("unresolved", row.type)
            assertTrue(details.text!!.contains("w1") && details.text!!.contains("w2"))
        }
    }

    @Test fun `SK-68 the last drink of the chat needs no ID`() {
        val reply = ChatMessage("m", "$day", "assistant", null, api_content = "[]", created_at = 0, chat_id = "day:$day")
        drink("w1"); drink("w2", time = "15:00", message = "m")
        assertEquals("w2", ask(RequestedAction("edit_drink", volume_ml = 500.0), listOf(reply)).second.targets.single().id)
        assertEquals("w2", ask(RequestedAction("delete_entry"), listOf(reply)).second.targets.single().id)
    }

    @Test fun `SK-68 delete_entry takes a drink, and a food takes its own drink with it`() {
        food("f", "Invented cola"); drink("c", "Invented cola", 330.0, "13:00", food = "f"); drink("w1")
        val water = ask(RequestedAction("delete_entry", entry_id = "w1")).second.targets.single()
        assertTrue(water.drink)
        assertEquals("Water · 250 mL", water.item)
        val cola = ask(RequestedAction("delete_entry", query = "cola")).second.targets.single()
        assertEquals("f", cola.id)
        assertTrue(!cola.drink)
        assertEquals("c", ask(RequestedAction("delete_entry", entry_id = "c")).second.targets.single().id)
    }

    @Test fun `SK-67 the log card counts the day's fluids`() {
        food("f", "Invented dal"); drink("w1", ml = 1200.0); drink("w2", time = "15:00")
        assertEquals("Fluids 1,450 mL", ask(RequestedAction("show_log")).second.fluids)
        runBlocking { db.drinkDao().clear() }
        assertNull(ask(RequestedAction("show_log")).second.fluids)
    }
}
