package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.chat.PlannedItem
import com.piyushdoorwar.ahaarly.core.chat.PlannedMeal
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.time.ChatDay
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

/** Spec 49: which day food goes to after midnight, for each way in that needs no Claude. Every food here is invented. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class MidnightChatTest {
    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java).allowMainThreadQueries().build()
    private val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(
        loadTool = { error("No Claude tool") }, connect = { _, _ -> error("No Claude call") }), HealthConnectGateway(context))
    private val zone = ZoneId.of("Asia/Kolkata")
    private val yesterday = LocalDate.parse("2026-12-19")
    private val today = LocalDate.parse("2026-12-20")
    private val older = LocalDate.parse("2026-12-12")
    private val late = at("2026-12-20T00:05")
    /** The chat, by its date; null is a chat I started. */
    private val filing = listOf(today to today, yesterday to yesterday, older to older, null to today)
    private val settings = Settings(photoDays = 7)
    private fun at(text: String): ZonedDateTime = LocalDateTime.parse(text).atZone(zone)
    private fun clock(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime().toString()

    @After fun close() = db.close()

    private fun id(daily: LocalDate?) = daily?.let(ChatDay::id) ?: "started"
    private val dal = FoodReference("dal", MyFood(name = "Invented dal", portion = 1.0, unit = "cup",
        nutrients = mapOf("kcal" to 162.75, "protein_g" to 9.0, "carbs_g" to 20.0, "fat_g" to 1.0)))
    private fun entry(id: String, meal: String = "lunch") = FoodEntry(id, "2026-12-08", 1796715000000L, 19_800, meal, "Invented dal", null, 1.0, "bowl",
        210.0, 11.0, 27.0, 7.0, 2.0, "{}", "high", null, proposal_message_id = null, status = "synced", created_at = 1, updated_at = 1)

    private suspend fun say(text: String, daily: LocalDate?, now: ZonedDateTime, opened: ZonedDateTime = now) {
        val read = chat.quickRead(text, settings, daily, now)
        assertTrue(text, read.complete)
        chat.saveLocalTurn(id(daily), daily, text, read, settings, now, opened = opened)
    }
    private suspend fun lastDrink(daily: LocalDate?) = db.drinkDao().observeChat(id(daily)).first().maxBy { it.consumedAt }

    @Test fun `NC-01 NC-06 quick water goes to the open chat's day at each side of midnight`() = runBlocking {
        for ((clock, day) in listOf("2026-12-19T23:59" to yesterday, "2026-12-20T00:00" to today, "2026-12-20T03:59" to today)) {
            say("250 ml water", day, at(clock))
            assertEquals(clock, "$day" to clock, lastDrink(day).let { it.date to clock(it.consumedAt) })
        }
        say("250 ml water", yesterday, late)
        assertEquals("yesterday's chat holds both", 4, db.dayDao().messages(id(yesterday)).size)
        assertTrue(db.drinkDao().all().filter { it.date == "$yesterday" }.any { clock(it.consumedAt) == "2026-12-19T12:00" })
    }

    @Test fun `NC-06 NC-08 quick entry files on the chat's day at the meal's usual time`() = runBlocking {
        for ((daily, day) in filing) {
            say("dinner 550 kcal", daily, late)
            val row = db.dayDao().proposalEntries(db.dayDao().messages(id(daily)).last().id).single()
            assertEquals("$day" to if (day == today) "2026-12-20T00:05" else "${day}T20:30", row.date to clock(row.eaten_at))
        }
    }

    @Test fun `NC-06 Select food files on the chat's day`() = runBlocking {
        for ((daily, day) in filing) {
            val row = chat.chooseSavedFood(id(daily), daily, dal, settings, late)
            assertEquals("$day" to if (day == today) "dinner" else "unknown", row.date to row.meal_type)
        }
    }

    @Test fun `NC-06 NC-08 FU-04 Log again files on the chat's day, now or at the meal's usual time`() = runBlocking {
        db.dayDao().insertEntries(listOf(entry("old")))
        for ((daily, day) in filing) {
            val message = requireNotNull(chat.logAgainMessage(id(daily), daily, listOf("old"), emptyList(), late))
            val copy = db.dayDao().proposalEntries(message).single()
            assertEquals("$day" to if (day == today) "2026-12-20T00:05" else "${day}T13:30", copy.date to clock(copy.eaten_at))
        }
    }

    @Test fun `NC-07 just had is now in every chat, and the food alone is the chat's`() = runBlocking {
        for (text in listOf("I just had 250 ml water", "just drank 250 ml water")) {
            say(text, yesterday, late)
            assertEquals(text, "$today" to "2026-12-20T00:05", lastDrink(yesterday).let { it.date to clock(it.consumedAt) })
        }
        assertEquals("$yesterday", chat.run { say("250 ml water", yesterday, late); db.drinkDao().all().minBy { it.consumedAt }.date })
    }

    @Test fun `NC-08 a stated late time is yesterday's in yesterday's chat and is left to Claude in today's`() = runBlocking {
        say("dinner 550 kcal at 23:30", yesterday, at("2026-12-20T00:10"))
        val row = db.dayDao().proposalEntries(db.dayDao().messages(id(yesterday)).last().id).single()
        assertEquals("$yesterday" to "2026-12-19T23:30", row.date to clock(row.eaten_at))
        assertFalse(chat.quickRead("dinner 550 kcal at 23:30", settings, today, at("2026-12-20T00:10")).complete)
    }

    @Test fun `NC-09 a chat dated after today files today`() = runBlocking {
        say("250 ml water", today.plusDays(1), late)
        assertEquals("$today", lastDrink(today.plusDays(1)).date)
    }

    @Test fun `NC-05 a drink from the Dashboard joins the chat of its own date`() = runBlocking {
        val drink = DrinkEntry("night", "$today", late.toInstant().toEpochMilli(), late.offset.totalSeconds, "Water", true, 250.0)
        chat.writeDrinkTurn(null, null, drink, null, late)
        chat.writeDrinkTurn(null, null, drink.copy(id = "older", date = "$older"), null, late)
        assertEquals(listOf(2, 0, 2), listOf(today, yesterday, older).map { db.dayDao().messages(id(it)).size })
        // NC-06: from the + menu it stays in the chat it was added to.
        chat.writeDrinkTurn(id(yesterday), yesterday, drink.copy(id = "past", date = "$yesterday"), null, late)
        assertEquals(2, db.dayDao().messages(id(yesterday)).size)
    }

    @Test fun `NC-05 MP-65 a planned meal at 00 05 goes to today's chat`() = runBlocking {
        val meal = PlannedMeal("snack", "Invented soup", listOf(PlannedItem("Soup", "1 bowl", 110.0, 4.0, 16.0, 3.0, 2.0, emptyList(), emptyList())))
        val message = requireNotNull(chat.addPlannedMeal("snack", meal, settings, late))
        assertEquals(id(today), db.dayDao().message(message)?.chat_id)
        assertEquals("$today", db.dayDao().proposalEntries(message).single().date)
        assertEquals("one a day", null, chat.addPlannedMeal("snack", meal, settings, at("2026-12-20T09:00")))
    }

    @Test fun `NC-10 the turn names the chat's day and the real time it was sent`() = runBlocking {
        for ((daily, day) in listOf(today to "2026-12-20 (Sun)", yesterday to "2026-12-19 (Sat)", older to "2026-12-12 (Sat)", null to "2026-12-20 (Sun)")) {
            val sent = requireNotNull(db.dayDao().message(chat.startTurn(id(daily), daily, "Invented soup", emptyList(), late)))
            assertEquals("the day it was sent", "$today", sent.date)
            assertTrue("Food day: $day; local time: 2026-12-20 00:05" in sent.api_content)
        }
    }

    @Test fun `NC-13 a card made before midnight keeps its date when it is opened after`() = runBlocking {
        val card = chat.chooseSavedFood(id(yesterday), yesterday, dal, settings, at("2026-12-19T23:58"))
        chat.chooseSavedFood(id(yesterday), yesterday, dal, settings, late)
        assertEquals(card, db.dayDao().entry(card.id))
        assertEquals("$yesterday" to "2026-12-19T23:58", card.date to clock(card.eaten_at))
    }

    @Test fun `NC-19 Select food opened at 23 59 and chosen at 00 01 keeps its date and chat`() = runBlocking {
        val opened = at("2026-12-19T23:59")
        for (daily in listOf(yesterday, null)) {
            val row = chat.chooseSavedFood(id(daily), daily, dal, settings, at("2026-12-20T00:01"), opened)
            assertEquals("$yesterday" to "dinner", row.date to row.meal_type)
            assertEquals("2026-12-19T23:59", clock(row.eaten_at))
            assertEquals(id(daily), db.dayDao().message(requireNotNull(row.proposal_message_id))?.chat_id)
        }
    }

    @Test fun `NC-19 a label editor opened at 23 59 and saved at 00 01 keeps its date`() = runBlocking {
        val text = "Per 100 g\nEnergy 100 kcal\nProtein 5 g\nCarbohydrate 11 g\nFat 4 g"
        val label = com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead(emptySet(), text, com.piyushdoorwar.ahaarly.core.barcode.LabelRules.read(text))
        for ((daily, words, expected) in listOf(Triple(yesterday, "", "2026-12-19T23:59"), Triple(null, "", "2026-12-19T23:59"), Triple(older, "", "2026-12-12T12:00"))) {
            val photo = java.io.File.createTempFile("midnight", ".jpg", context.cacheDir).apply { writeText("fixture") }
            assertTrue(chat.reviewLocalLabel(id(daily), daily, "Invented snack", "25", listOf(photo), label, settings, at("2026-12-20T00:01"),
                "label-$daily", at("2026-12-19T23:59"), words))
            val row = db.dayDao().proposalEntries(db.dayDao().messages(id(daily)).last().id).single()
            assertEquals(expected.take(10) to expected, row.date to clock(row.eaten_at))
        }
    }

    @Test fun `NC-02 a day chat with nothing sent is never stored, so the next day has none`() = runBlocking {
        chat.quickRead("250 ml water", settings, yesterday, late)
        assertTrue(db.dayDao().conversations().first().isEmpty())
        say("250 ml water", yesterday, late)
        assertEquals(listOf(id(yesterday)), db.dayDao().conversations().first().map { it.id })
    }

    @Test fun `NC-04 a chat counts as used after something I send or a card that came since midnight`() = runBlocking {
        val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
        suspend fun used() = db.dayDao().usedSince(id(yesterday), midnight)
        assertFalse("nothing in it", used())
        say("250 ml water", yesterday, at("2026-12-19T23:58"))
        assertFalse("a card from before midnight", used())
        val sent = chat.startTurn(id(yesterday), yesterday, "Invented soup", emptyList(), at("2026-12-19T23:59"))
        assertFalse("sent before midnight, still running", used())
        val reply = ChatMessage("reply", "$yesterday", "assistant", "Noted.", api_content = "[]", created_at = midnight + 60_000, chat_id = id(yesterday))
        db.dayDao().insert(reply)
        assertFalse("a plain answer after midnight", used())
        db.dayDao().insertEntries(listOf(entry("card").copy(status = "proposed", proposal_message_id = "reply")))
        assertTrue("a review card after midnight", used())
        db.dayDao().resolveProposal("reply", "user_discarded")
        assertFalse(used())
        chat.discardUnanswered(id(yesterday), sent)
        say("250 ml water", yesterday, late)
        assertTrue("sent after midnight", used())
    }

    @Test fun `NC-17 the newest unsaved card of a chat is found, with a drink too, until it is saved or discarded`() = runBlocking {
        suspend fun unsaved() = db.dayDao().observeUnsavedCard(id(yesterday)).first()
        assertEquals(null, unsaved())
        val food = chat.chooseSavedFood(id(yesterday), yesterday, dal, settings, at("2026-12-19T20:00"))
        assertEquals(food.proposal_message_id, unsaved())
        say("250 ml water", yesterday, at("2026-12-19T21:00"))
        val water = db.dayDao().messages(id(yesterday)).last().id
        assertEquals("a card of drinks alone", water, unsaved())
        db.drinkDao().discard(water)
        assertEquals(food.proposal_message_id, unsaved())
        db.dayDao().updateEntries(listOf(food.copy(status = "synced")))
        assertEquals(null, unsaved())
    }

    @Test fun `NC-18 deleting today's used chat leaves nothing behind`() = runBlocking {
        say("250 ml water", today, late)
        assertTrue(chat.deleteChat(id(today)))
        assertTrue(db.dayDao().conversations().first().isEmpty() && db.dayDao().messages(id(today)).isEmpty())
    }
}
