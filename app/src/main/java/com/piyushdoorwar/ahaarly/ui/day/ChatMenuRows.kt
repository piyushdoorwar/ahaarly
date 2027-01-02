package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.chat.chatHistoryDate
import com.piyushdoorwar.ahaarly.core.time.ChatDay
import com.piyushdoorwar.ahaarly.data.db.Conversation
import java.time.LocalDate
import java.time.ZoneId

/** One chat of the menu. [stored] is false for a day chat that holds nothing yet, so it has no options (NC-18). */
internal data class ChatMenuRow(val chat: Conversation, val date: LocalDate, val stored: Boolean = true)

/** NC-02, DC-20: a draft that keeps an unused day's chat in the menu. */
internal fun draftedDays(drafts: Map<String, ChatDraft>): Set<LocalDate> =
    drafts.filterValues { it.holdsSomething || it.change != null }.keys.mapNotNullTo(mutableSetOf(), ChatDay::ofId)

/**
 * NC-02, NC-18: today's chat is always first, also before anything is stored for it. Under it, a day whose
 * chat holds only an unsent draft; then the stored chats, the last used first.
 */
internal fun chatMenuRows(chats: List<Conversation>, drafted: Set<LocalDate>, today: LocalDate, zone: ZoneId): List<ChatMenuRow> {
    val rows = storedChatRows(chats, zone)
    val stored = chats.mapTo(mutableSetOf(), Conversation::id)
    fun empty(day: LocalDate, title: String) = ChatMenuRow(Conversation(ChatDay.id(day), day.toString(), 0, 0, title), day, stored = false)
    val (current, others) = rows.partition { it.chat.id == ChatDay.id(today) }
    return current.ifEmpty { listOf(empty(today, "Today")) } +
        drafted.filter { it != today && ChatDay.id(it) !in stored }.sortedDescending().map { empty(it, "") } + others
}

internal fun storedChatRows(chats: List<Conversation>, zone: ZoneId): List<ChatMenuRow> = chats.map { chat ->
    ChatMenuRow(chat, chatHistoryDate(chat.daily_date?.let(LocalDate::parse), chat.created_at, zone))
}
