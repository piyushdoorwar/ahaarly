package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.chat.ChangeReply
import com.piyushdoorwar.ahaarly.core.time.ChatDay
import com.piyushdoorwar.ahaarly.data.db.Conversation
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spec 49: the chat menu, the lines above the composer and what Go to today takes along. */
class MidnightChatUiTest {
    private val second = LocalDate.of(2027, 1, 2)
    private val third = second.plusDays(1)
    private val fourth = third.plusDays(1)
    private fun day(date: LocalDate, title: String = "Invented dal", used: Long = 0) = Conversation(ChatDay.id(date), "$date", 0, used, title)
    private val started = Conversation("started", null, 1_700_000_000_000, 900, "Invented snacks")
    private fun menu(chats: List<Conversation>, today: LocalDate, drafts: Map<String, ChatDraft> = emptyMap()) =
        chatMenuRows(chats, draftedDays(drafts), today, ZoneOffset.UTC)
    private fun source(name: String) = listOf("src/main", "app/src/main").map { File("$it/java/com/piyushdoorwar/ahaarly/$name") }.first(File::exists).readText()

    @Test fun `NC-02 the operator's example, an empty 3 Jan is there all day and gone on 4 Jan`() {
        val chats = listOf(day(second))
        val onThird = menu(chats, third)
        assertEquals(listOf(ChatDay.id(third), ChatDay.id(second)), onThird.map { it.chat.id })
        assertEquals("Today" to third, onThird.first().let { it.chat.title to it.date })
        assertEquals(listOf(ChatDay.id(fourth), ChatDay.id(second)), menu(chats, fourth).map { it.chat.id })
    }

    @Test fun `NC-02 today's chat is first, also when others were used later`() {
        val chats = listOf(started, day(second, used = 800), day(third, used = 100))
        assertEquals(listOf(ChatDay.id(third), "started", ChatDay.id(second)), menu(chats, third).map { it.chat.id })
        assertEquals("once used it is stored and keeps its title", true to "Invented dal", menu(chats, third).first().let { it.stored to it.chat.title })
    }

    @Test fun `NC-02 an unsent draft keeps a day in the menu until it is gone, and a day not opened has none`() {
        val typed = mapOf(ChatDay.id(third) to ChatDraft(text = "half a"))
        assertEquals(listOf(fourth, third, second), menu(listOf(day(second)), fourth, typed).map { it.date })
        assertEquals(listOf(fourth, third, second), menu(listOf(day(second)), fourth, mapOf(ChatDay.id(third) to ChatDraft(photos = listOf(File("a.jpg"))))).map { it.date })
        val attached = ChatDraft(change = ChangeReply(listOf("entry-1"), listOf("Invented dal")))
        assertEquals("DC-20", listOf(fourth, third, second), menu(listOf(day(second)), fourth, mapOf(ChatDay.id(third) to attached)).map { it.date })
        assertEquals(listOf(fourth, second), menu(listOf(day(second)), fourth, mapOf(ChatDay.id(third) to ChatDraft(text = "  "))).map { it.date })
        assertEquals("a draft in a stored chat adds no second row", 2, menu(listOf(day(third)), fourth, typed).size)
        assertEquals("nor does one in a started chat", 1, menu(emptyList(), fourth, mapOf("started" to ChatDraft(text = "half a"))).size)
    }

    @Test fun `NC-18 a chat with nothing stored has no Rename or Delete`() {
        assertEquals(listOf(false, false, true), menu(listOf(day(second)), fourth, mapOf(ChatDay.id(third) to ChatDraft(text = "x"))).map { it.stored })
        assertTrue(menu(listOf(day(third)), third).first().stored)
        val screen = source("ui/day/ChatMenu.kt")
        assertTrue("if (stored) Box(Modifier.size(48.dp)" in screen)
        assertTrue("onLongClick = { options = true }.takeIf { stored }" in screen)
        assertTrue("if (stored && !action.busy && event.type" in screen)
        assertTrue("if (stored && !action.busy) awaitPointerEventScope" in screen)
    }

    @Test fun `NC-18 deleting today's used chat leaves a new empty one in its place`() {
        assertEquals(listOf(false, true), menu(listOf(day(second)), third).map { it.stored })
    }

    @Test fun `NC-15 unsent text and photos go to today's empty draft`() {
        val draft = ChatDraft(text = "2 roti", photos = listOf(File("a.jpg")), dictated = true)
        assertEquals(mapOf("today" to draft), draftsMovedTo(mapOf("past" to draft), "past", "today"))
        assertEquals(mapOf("today" to draft, "other" to draft), draftsMovedTo(mapOf("past" to draft, "today" to ChatDraft(), "other" to draft), "past", "today"))
    }

    @Test fun `NC-15 each chat keeps its own draft when today has one, and a change or a correction stays`() {
        val draft = ChatDraft(text = "2 roti")
        assertNull(draftsMovedTo(mapOf("past" to draft, "today" to ChatDraft(text = "tea")), "past", "today"))
        assertNull(draftsMovedTo(mapOf("past" to draft, "today" to ChatDraft(change = ChangeReply(listOf("id"), listOf("Invented dal")))), "past", "today"))
        assertNull(draftsMovedTo(mapOf("past" to draft.copy(change = ChangeReply(listOf("id"), listOf("Invented dal")))), "past", "today"))
        assertNull(draftsMovedTo(mapOf("past" to draft.copy(replaces = "unanswered")), "past", "today"))
        assertNull(draftsMovedTo(emptyMap(), "past", "today"))
        assertNull(draftsMovedTo(mapOf("today" to draft), "today", "today"))
    }

    @Test fun `NC-14 NC-17 the lines name the day`() {
        val date = LocalDate.of(2026, 12, 31)
        assertEquals("Adding to Thu, 31 Dec", pastChatNote(date))
        assertEquals("Thu, 31 Dec has food not saved", unsavedCardNote(date))
        assertEquals("Go to today", GO_TO_TODAY)
    }

    @Test fun `NC-04 a sheet, a photo and dictation hold the chat at midnight`() {
        assertTrue("HoldsChat(attachmentSheet != null || dictation.listening)" in source("ui/day/ChatComposer.kt"))
        assertTrue("HoldsChat()" in source("ui/day/PhotoViewer.kt"))
        assertTrue("val surfaceOpen = openOverChat.intValue > 0 ||" in source("ui/day/DayScreen.kt"))
        val activity = source("MainActivity.kt")
        assertTrue("day.leftScreen()" in activity.substringAfter("override fun onStop()").substringBefore("override fun onResume()"))
        assertFalse("day.leftScreen()" in activity.substringAfter("override fun onPause()"))
    }

    @Test fun `NC-03 NC-05 every other way in opens today's chat`() {
        val activity = source("MainActivity.kt")
        assertEquals("a reminder, a shortcut or a share, and a plan with no card", 3, Regex("day\\.openToday\\(\\)").findAll(activity).count())
        val model = source("ui/day/DayViewModel.kt")
        assertTrue("MutableStateFlow(ChatSelection.today(_today.value))" in model)
        assertTrue("ChatSelection.today(_today.value)" in model.substringAfter("internal fun logAgainToday(").substringBefore("openReview = message"))
        assertTrue("PlanReviewTarget(ChatDay.id(day), id)" in source("ui/plan/MealPlanViewModel.kt"))
    }
}
