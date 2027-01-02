package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangeReplyTest {
    private val a = "01a2d28a-a58e-71a7-a9be-586a1c13da30"
    private val b = "01a2d28a-a58e-71a7-a9be-586a1c13da31"
    private fun entry(id: String, name: String) = buildJsonObject { put("entry_id", id); put("name", name) }

    @Test fun `FU-08 the title is the food, or the first food and a count`() {
        assertEquals("Invented pak", ChangeReply(listOf(a), listOf("Invented pak")).title)
        assertEquals("Roti and 1 more", ChangeReply.title(listOf("Roti", "Dal")))
        assertEquals("Roti and 3 more", ChangeReply.title(listOf("Roti", "Dal", "Rice", "Curd")))
        assertFalse(a in ChangeReply(listOf(a), listOf("Invented pak")).goneReason)
    }

    @Test fun `FU-10 removed entries are left out and the names follow the log`() {
        val both = ChangeReply(listOf(a, b), listOf("Roti", "Dal"))
        assertEquals("Roti and 1 more", both.current(mapOf(a to "Roti", b to "Dal"))?.title)
        assertEquals(ChangeReply(listOf(b), listOf("Dal fry")), both.current(mapOf(b to "Dal fry")))
        assertNull(both.current(emptyMap()))
        assertEquals("These items are no longer in your log. Remove them to send this as a new message.", both.goneReason)
        assertEquals("Roti is no longer in your log. Remove it to send this as a new message.",
            ChangeReply(listOf(a), listOf("Roti")).goneReason)
    }

    @Test fun `FU-09 the app reads back its own block and never my words`() {
        val block = ChangeReply.block("Invented \"pak\"", listOf(entry(a, "Invented \"pak\"")))
        val mine = RequestPlan.text("Food day: 2026-12-10 (Thu); local time: 2026-12-10 15:00 Z\nmake it 2")
        assertEquals(SentChange("Invented \"pak\"", listOf(a)), ChangeReply.sent(JsonArray(listOf(block, mine)).toString()))
        val typed = RequestPlan.text("Food day: 2026-12-10 (Thu); local time: 2026-12-10 15:00 Z\n" +
            requireNotNull(ChangeReply.blockText(JsonArray(listOf(block)).toString())))
        assertNull(ChangeReply.sent(JsonArray(listOf(typed)).toString()))
        assertNull(ChangeReply.sent("[]"))
    }

    @Test fun `FU-11 a retry refreshes the values under the same title`() {
        val blocks = JsonArray(listOf(ChangeReply.block("Roti", listOf(entry(a, "Roti"))), RequestPlan.text("make it 2")))
        val again = ChangeReply.replaceBlock(blocks, listOf(entry(a, "Butter roti")))
        assertEquals(SentChange("Roti", listOf(a)), ChangeReply.sent(again.toString()))
        assertTrue("Butter roti" in again.toString())
        assertEquals(blocks[1], again[1])
    }

    @Test fun `FU-12 older text loses the reference and keeps my words`() {
        fun legacy(text: String) = ChangeReply.legacy(text)?.let { Triple(it.change.title, it.change.ids, it.words) }
        assertEquals(Triple("Invented pak", listOf(a), "make it 2"),
            legacy("Change the Invented pak: make it 2\n\nSelected entry reference(s): $a"))
        assertEquals(Triple("Invented pak", listOf(a), "make it 2"),
            legacy("Change the Invented pak: \n\nSelected entry reference(s): $a make it 2"))
        assertEquals(Triple("Invented pak", listOf(a), "make it 2"),
            legacy("make it 2Change the Invented pak: \n\nSelected entry reference(s): $a"))
        assertEquals(Triple("Invented pak", listOf(a), ""), legacy("Change the Invented pak: \n\nSelected entry reference(s): $a"))
        assertEquals(Triple("Logged items", listOf(a, b), "the dal was half"),
            legacy("Change the dal was half\n\nSelected entry reference(s): $a, $b"))
        assertNull(legacy("Change the Invented pak: make it 2\n\nSelected entry reference(s): soon"))
        assertNull(legacy("Change the Invented pak: make it 2"))
        assertEquals(Triple("Logged items", listOf(a), "make that 2"), legacy("make that 2\n\nSelected entry reference(s): $a"))
        assertEquals(Triple("Logged items", listOf(a), ""), legacy("Selected entry reference(s): $a"))
        assertEquals("Change... tapped on two cards", Triple("Roti and 1 more", listOf(a, b), "make it 2"),
            legacy("Change the Roti: Change the Invented pak: make it 2\n\nSelected entry reference(s): $a\n\nSelected entry reference(s): $b"))
        assertEquals("Change the Invented pak: make it 2",
            ChangeReply.withoutReference("Change the Invented pak: make it 2\n\nSelected entry reference(s): $a"))
    }
}
