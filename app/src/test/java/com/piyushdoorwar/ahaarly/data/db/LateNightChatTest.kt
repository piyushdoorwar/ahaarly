package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import com.piyushdoorwar.ahaarly.core.chat.PlannedMeal
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** DC-03a: what is logged in the late-night chat, and where its messages stay. Every food here is invented. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class LateNightChatTest {
    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java).allowMainThreadQueries().build()
    private val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(
        loadTool = { error("No Claude tool") }, connect = { _, _ -> error("No Claude call") }), HealthConnectGateway(context))
    private val zone = ZoneId.of("Asia/Kolkata")
    private val evening = LocalDate.parse("2026-12-19")
    private val today = LocalDate.parse("2026-12-20")
    private val settings = Settings(photoDays = 7)
    private fun at(text: String): ZonedDateTime = LocalDateTime.parse(text).atZone(zone)
    private fun clock(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime().toString()

    @After fun close() = db.close()

    private suspend fun water(now: ZonedDateTime): DrinkEntry {
        val read = chat.quickRead("250 ml water", settings, evening, now)
        assertTrue(read.complete)
        chat.saveLocalTurn("day:$evening", evening, "250 ml water", read, settings, now)
        return db.drinkDao().observeChat("day:$evening").first().last()
    }

    @Test fun `DC-03a undated drinks in the current chat follow the clock and the chat stays`() = runBlocking {
        assertEquals("2026-12-19", water(at("2026-12-19T23:59")).date)
        val midnight = water(at("2026-12-20T00:00"))
        assertEquals("2026-12-20" to "2026-12-20T00:00", midnight.date to clock(midnight.consumedAt))
        assertEquals("2026-12-20", water(at("2026-12-20T03:59")).date)
        assertEquals(6, db.dayDao().messages("day:$evening").size)
        assertEquals("2026-12-19", db.dayDao().conversation("day:$evening")?.daily_date)
        assertTrue(db.dayDao().messages("day:$today").isEmpty())
    }

    @Test fun `DC-03a DC-13 from 04 00 the same chat files undated drinks on its own date`() = runBlocking {
        val row = water(at("2026-12-20T04:00"))
        assertEquals("2026-12-19" to "2026-12-19T12:00", row.date to clock(row.consumedAt))
    }

    @Test fun `DC-03a DH-46 a drink added on the Dashboard at 01 00 joins the current chat`() = runBlocking {
        val now = at("2026-12-20T01:00")
        val drink = DrinkEntry("night", "2026-12-20", now.toInstant().toEpochMilli(), now.offset.totalSeconds, "Water", true, 250.0)
        chat.writeDrinkTurn(null, null, drink, null, now)
        assertEquals(2, db.dayDao().messages("day:$evening").size)
        chat.writeDrinkTurn(null, null, drink.copy(id = "older", date = "2026-12-12"), null, now)
        assertEquals(2, db.dayDao().messages("day:2026-12-12").size)
        chat.writeDrinkTurn(null, null, drink.copy(id = "morning"), null, at("2026-12-20T09:00"))
        assertEquals(2, db.dayDao().messages("day:$today").size)
    }

    @Test fun `DC-03a FU-04 Log again at 01 00 is dated now on the new date`() = runBlocking {
        val now = at("2026-12-20T01:00")
        val source = FoodEntry("old", "2026-12-08", 1796715000000L, 19_800, "lunch", "Invented dal", null, 1.0, "bowl",
            210.0, 11.0, 27.0, 7.0, 2.0, "{}", "high", null, proposal_message_id = null, status = "synced", created_at = 1, updated_at = 1)
        db.dayDao().insertEntries(listOf(source))
        val message = requireNotNull(chat.logAgainMessage("day:$evening", evening, listOf("old"), emptyList(), now))
        val copy = db.dayDao().proposalEntries(message).single()
        assertEquals("2026-12-20" to "2026-12-20T01:00", copy.date to clock(copy.eaten_at))
        // An earlier day's chat keeps its own date, at this clock time on that date.
        val earlier = LocalDate.parse("2026-12-12")
        val other = db.dayDao().proposalEntries(requireNotNull(chat.logAgainMessage("day:$earlier", earlier, listOf("old"), emptyList(), now))).single()
        assertEquals("2026-12-12" to "2026-12-12T01:00", other.date to clock(other.eaten_at))
    }

    @Test fun `DC-03a MP-65 a planned meal at 01 00 is the new date's, in the current chat`() = runBlocking {
        val meal = PlannedMeal("snack", "Invented soup", listOf(PlannedItem("Soup", "1 bowl", 110.0, 4.0, 16.0, 3.0, 2.0, emptyList(), emptyList())))
        val message = requireNotNull(chat.addPlannedMeal("snack", meal, settings, at("2026-12-20T01:00")))
        assertEquals("day:$evening", db.dayDao().message(message)?.chat_id)
        assertEquals("2026-12-20", db.dayDao().proposalEntries(message).single().date)
        assertEquals("one a day", null, chat.addPlannedMeal("snack", meal, settings, at("2026-12-20T09:00")))
    }

    @Test fun `SK-09 a message sent at 01 00 tells Claude the new date`() = runBlocking {
        val id = chat.startTurn("day:$evening", evening, "One bowl of invented soup", emptyList(), at("2026-12-20T01:00"))
        val sent = requireNotNull(db.dayDao().message(id))
        assertEquals("2026-12-20" to "day:$evening", sent.date to sent.chat_id)
        assertTrue("Food day: 2026-12-20 (Sun); local time: 2026-12-20 01:00" in sent.api_content)
        assertFalse("2026-12-19" in sent.api_content)
    }
}
