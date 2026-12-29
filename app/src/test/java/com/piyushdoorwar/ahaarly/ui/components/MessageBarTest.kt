package com.piyushdoorwar.ahaarly.ui.components

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageBarTest {
    private val log = mutableListOf<String>()
    private fun undo(text: String, screen: String? = null) =
        AppMessage(text, "Undo", screen, onEnd = { log += "end $text" }, onAction = { log += "undo $text" })

    @Test fun `UC-23 no screen uses an Android toast or a snackbar of its own`() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first(File::exists)
        val found = root.walk().filter { it.extension == "kt" }
            .filter { file -> file.readText().let { "Toast.makeText" in it || "SnackbarHost" in it } }.map(File::getName).toList()
        assertEquals(emptyList<String>(), found)
    }

    @Test fun `UC-24 what cannot be taken back says so, and a removal says what leaves Health Connect`() {
        val ui = listOf(File("src/main/java/com/piyushdoorwar/ahaarly/ui"), File("app/src/main/java/com/piyushdoorwar/ahaarly/ui")).first(File::exists)
        for ((file, text) in listOf(
            "day/ChatMenu.kt" to "your next Drive backup. It can't be undone.",
            "plan/MealPlanScreen.kt" to "Food you already logged stays. It can't be undone.",
            "settings/UsageScreen.kt" to "stay as they are. It can't be undone.",
            "settings/BackupScreen.kt" to "with the contents of the backup. It can't be undone.",
            "settings/BackupScreen.kt" to "copies from Google Drive. It can't be undone.",
            "day/ChatActionCard.kt" to "removes the entry from the food log and Health Connect.",
            "dashboard/DrinkLogScreen.kt" to "removes the drink from the drink log and Health Connect.",
        )) assertTrue(file, text in File(ui, file).readText())
    }

    @Test fun `UC-23 a new message replaces the old one, whose undo is then final`() {
        val messages = Messages()
        val first = undo("a")
        messages.show(first)
        messages.show("Copied")
        assertEquals(listOf("end a"), log)
        assertFalse(messages.act(first))
        messages.end(first)
        assertEquals(listOf("end a"), log)
        assertEquals("Copied", messages.current.value?.text)
    }

    @Test fun `UC-23 the action and the end never both run`() {
        val messages = Messages()
        val message = undo("a")
        messages.show(message)
        assertTrue(messages.act(message))
        messages.end(message)
        assertFalse(messages.act(message))
        assertEquals(listOf("undo a"), log)
        assertNull(messages.current.value)
    }

    @Test fun `UC-23 changing screen keeps a message except a wait that belongs to that screen`() {
        val messages = Messages()
        messages.show("Copied")
        messages.endWait("food_log"); messages.endWait()
        assertEquals("Copied", messages.current.value?.text)
        messages.show(undo("a", "food_log"))
        messages.endWait("drinks")
        assertEquals("a", messages.current.value?.text)
        messages.endWait("food_log")
        assertNull(messages.current.value)
        messages.show(undo("b", "drinks"))
        messages.endWait()
        assertEquals(listOf("end a", "end b"), log)
    }

    @Test fun `UC-23 4 seconds, 5 with an action, and the time stands still while paused`() = runBlocking {
        assertEquals(4_000, AppMessage("Copied").baseMillis)
        assertEquals(5_000, undo("a").baseMillis)
        assertEquals(10_000, AppMessage("Removed", "Undo", millis = MESSAGE_REMOVAL_MILLIS).baseMillis) // FL-19
        assertEquals(5_000, AppMessage("Saved to My Foods", opensMyFoods = true).baseMillis)
        var now = 0L
        runMessageTime(5_000, { now in 1_000L..3_000L }, { now }) { now += it }
        assertTrue("$now", now in 7_000L..7_200L)
        now = 0
        runMessageTime(5_000, { false }, { now }) { now += it }
        assertEquals(5_000L, now)
    }
}
