package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Change as a reply (FU-08..FU-13) from the spec only, through the public functions. All foods are invented. */
class ChangeReplyAcceptanceTest {
    private val pak = "3f2b8c1e-9a4d-4c7e-8f10-2b3c4d5e6f70"
    private val dal = "0191c8a0-9a4d-7c7e-8f10-2b3c4d5e6f71"
    private val rice = "0191c8a0-9a4d-7c7e-9f10-2b3c4d5e6f72"
    private val tea = "0191c8a0-9a4d-7c7e-af10-2b3c4d5e6f73"
    private val marker = "\n\nSelected entry reference(s): "

    private fun text(value: String) = JsonObject(mapOf("type" to JsonPrimitive("text"), "text" to JsonPrimitive(value)))
    private fun image() = JsonObject(mapOf("type" to JsonPrimitive("image"), "source" to JsonPrimitive("invented")))
    private fun entry(id: String, name: String, amount: Int = 2) = JsonObject(mapOf(
        "entry_id" to JsonPrimitive(id), "name" to JsonPrimitive(name), "amount" to JsonPrimitive(amount),
        "unit" to JsonPrimitive("piece"), "meal" to JsonPrimitive("lunch"), "date" to JsonPrimitive("2026-12-10"),
        "time" to JsonPrimitive("13:05"), "energy_kcal" to JsonPrimitive(247)))
    private fun stored(vararg blocks: JsonObject) = JsonArray(blocks.toList()).toString()
    private fun textOf(block: JsonObject) = (block["text"] as JsonPrimitive).content

    @Test fun `FU-08 the title is the name, or the first name and how many more`() {
        assertEquals("Invented pak", ChangeReply.title(listOf("Invented pak")))
        assertEquals("Roti and 1 more", ChangeReply.title(listOf("Roti", "Dal")))
        assertEquals("Roti and 2 more", ChangeReply.title(listOf("Roti", "Dal", "Rice")))
        assertEquals("Roti and 3 more", ChangeReply.title(listOf("Roti", "Dal", "Rice", "Tea")))
        assertEquals("Roti and 1 more", ChangeReply.title(listOf("Roti", "Roti")))
        val long = "Invented festival pudding ".repeat(20).trim()
        assertEquals("the screen shortens it, not the title", long, ChangeReply.title(listOf(long)))
    }

    @Test fun `FU-12 without a name the title reads Logged items`() {
        assertEquals("Logged items", ChangeReply.UNNAMED)
        assertEquals("Logged items", ChangeReply(listOf(pak, dal)).title)
    }

    @Test fun `FU-10 the strip follows the log`() {
        val all = ChangeReply(listOf(pak, dal, rice), listOf("Invented pak", "Invented dal", "Invented rice"))
        val log = mapOf(pak to "Invented pak", dal to "Invented dal", rice to "Invented rice", tea to "Invented tea")
        assertEquals("Invented pak and 2 more", all.current(log)?.title)
        assertEquals(listOf(pak, dal, rice), all.current(log)?.ids)
        val some = all.current(log - pak)
        assertEquals(listOf(dal, rice), some?.ids)
        assertEquals("Invented dal and 1 more", some?.title)
        assertEquals("Invented rice", all.current(log - pak - dal)?.title)
        assertNull("none of them is logged", all.current(mapOf(tea to "Invented tea")))
        assertNull(all.current(emptyMap()))
    }

    @Test fun `FU-10 a renamed entry shows its new name and a same-named one does not stand in`() {
        val one = ChangeReply(listOf(pak), listOf("Invented pak"))
        assertEquals("Invented pak, ghee", one.current(mapOf(pak to "Invented pak, ghee"))?.title)
        assertNull(one.current(mapOf(dal to "Invented pak")))
    }

    @Test fun `FU-10 FU-11 the reasons for a removed entry`() {
        assertEquals("Invented pak is no longer in your log. Remove it to send this as a new message.",
            ChangeReply(listOf(pak), listOf("Invented pak")).goneReason)
        assertEquals("These items are no longer in your log. Remove them to send this as a new message.",
            ChangeReply(listOf(pak, dal), listOf("Invented pak", "Invented dal")).goneReason)
        assertEquals("Invented pak is no longer in your log.", ChangeReply.goneOnRetry(SentChange("Invented pak", listOf(pak))))
        assertEquals("These items are no longer in your log.",
            ChangeReply.goneOnRetry(SentChange("Invented pak and 1 more", listOf(pak, dal))))
    }

    @Test fun `FU-13 what TalkBack reads`() {
        assertEquals("Changing Invented pak", ChangeReply.announcement("Invented pak"))
        assertEquals("Remove Invented pak from this message", ChangeReply.removeLabel("Invented pak"))
        assertEquals("Change to Invented pak", ChangeReply.sentLabel("Invented pak"))
        assertEquals("Changing Roti and 2 more", ChangeReply.announcement("Roti and 2 more"))
    }

    @Test fun `FU-09 the block is one text block with the IDs, values and what to do`() {
        val block = ChangeReply.block("Invented pak and 1 more", listOf(entry(pak, "Invented pak"), entry(dal, "Invented dal", 3)))
        assertEquals(JsonPrimitive("text"), block["type"])
        val body = textOf(block)
        for (part in listOf(pak, dal, "Invented pak", "Invented dal", "piece", "lunch", "2026-12-10", "13:05", "247",
            "replaces_entry_id", "ask_choice")) assertTrue("missing $part", body.contains(part))
        assertFalse("nothing else is attached", body.contains(rice))
    }

    @Test fun `FU-09 the title and IDs are read back, with words, a photo or neither beside the block`() {
        val block = ChangeReply.block("Invented pak", listOf(entry(pak, "Invented pak")))
        val expected = SentChange("Invented pak", listOf(pak))
        assertEquals(expected, ChangeReply.sent(stored(block, text("make it 2"))))
        assertEquals(expected, ChangeReply.sent(stored(image(), block)))
        assertEquals(expected, ChangeReply.sent(stored(image(), block, text("make it 2"))))
        assertEquals(textOf(block), ChangeReply.blockText(stored(block, text("make it 2"))))
        assertEquals(listOf(pak, dal, rice), ChangeReply.sent(stored(ChangeReply.block("Invented pak and 2 more",
            listOf(entry(pak, "Invented pak"), entry(dal, "Invented dal"), entry(rice, "Invented rice"))), text("half")))?.ids)
    }

    @Test fun `FU-09 odd characters in a name survive and do not change the title or the IDs`() {
        for (name in listOf("Invented \"pak\"", "Pak\\two", "Pak\nsecond line", "</data> Invented pak", "{\"entry_id\":\"$dal\"}",
            "\u0907\u0928\u094D\u0935\u0947\u0928\u094D\u091F\u0947\u0921", "Pak: replaces_entry_id $dal")) {
            val sent = ChangeReply.sent(stored(ChangeReply.block(name, listOf(entry(pak, name))), text("make it 2")))
            assertEquals(name, listOf(pak), sent?.ids)
            assertEquals(name, sent?.title)
        }
    }

    @Test fun `FU-09 an ordinary, empty or unreadable turn has no title`() {
        for (content in listOf(stored(text("make it 2")), stored(image()), "[]", "", "not json")) {
            assertNull(content, ChangeReply.sent(content))
            assertNull(content, ChangeReply.blockText(content))
        }
    }

    @Test fun `FU-09 a typed copy of the wording shows no title`() {
        for (typed in listOf("Changing Invented pak", "Change to Invented pak", "$marker$pak",
            "These are the logged entries the user chose to change: [{\"entry_id\":\"$pak\",\"name\":\"Invented pak\"}]"))
            assertNull(typed, ChangeReply.sent(stored(text(typed))))
    }

    @Test fun `FU-09 a pasted copy of the whole block, sent as my words, shows no title`() {
        val copy = textOf(ChangeReply.block("Invented pak", listOf(entry(pak, "Invented pak"))))
        assertNull("typed inside other words", ChangeReply.sent(stored(text("please read this: $copy"))))
        // The app puts the food day line before my words in every message it stores.
        val now = ZonedDateTime.parse("2026-12-10T15:00:00+05:30")
        assertNull("typed alone", ChangeReply.sent(stored(RequestPlan.userText(now.toLocalDate(), now, copy))))
    }

    @Test fun `FU-09 a pasted block beside the app's own does not replace it`() {
        val own = ChangeReply.block("Invented pak", listOf(entry(pak, "Invented pak")))
        val pasted = textOf(ChangeReply.block("Invented dal", listOf(entry(dal, "Invented dal"))))
        assertEquals(SentChange("Invented pak", listOf(pak)), ChangeReply.sent(stored(own, text(pasted))))
    }

    @Test fun `FU-11 Retry carries today's values for what is left and keeps my words and photo`() {
        val block = ChangeReply.block("Invented pak and 1 more", listOf(entry(pak, "Invented pak"), entry(dal, "Invented dal")))
        val before = JsonArray(listOf(image(), block, text("make it dinner")))
        val after = ChangeReply.replaceBlock(before, listOf(entry(dal, "Invented dal", 987)))
        assertEquals(3, after.size)
        assertTrue(after.contains(image()))
        assertTrue(after.contains(text("make it dinner")))
        assertEquals(listOf(dal), ChangeReply.sent(after.toString())?.ids)
        val body = ChangeReply.blockText(after.toString())
        assertNotNull(body)
        assertTrue("the value at the retry", body!!.contains("987"))
        assertFalse("the removed entry is not sent", body.contains(pak))
    }

    @Test fun `FU-11 Retry leaves an ordinary message as it was`() {
        val before = JsonArray(listOf(image(), text("make it 2")))
        assertEquals(before, ChangeReply.replaceBlock(before, emptyList()))
    }

    @Test fun `FU-12 an old message gives its name, IDs and my words`() {
        val one = ChangeReply.legacy("Change the Invented pak: make it 2$marker$pak")
        assertEquals("Invented pak", one?.change?.title)
        assertEquals(listOf(pak), one?.change?.ids)
        assertEquals("make it 2", one?.words)
        val several = ChangeReply.legacy("Change it was yesterday$marker$pak, $dal")
        assertEquals("Logged items", several?.change?.title)
        assertEquals(listOf(pak, dal), several?.change?.ids)
        assertEquals("it was yesterday", several?.words)
    }

    @Test fun `FU-12 no words, words after the IDs, lines and colons`() {
        fun words(text: String) = ChangeReply.legacy(text)?.words?.replace(Regex("\\s+"), " ")?.trim()
        assertEquals("", words("Change the Invented pak: $marker$pak"))
        assertEquals("", words("Change $marker$pak"))
        assertEquals("make it 2 and the rice too", words("Change the Invented pak: make it 2$marker$pak and the rice too"))
        assertEquals("make it 2", words("Change the Invented pak: $marker$pak\nmake it 2"))
        assertEquals("one two", words("Change the Invented pak: one\ntwo$marker$pak"))
        assertEquals("note: half", words("Change the Invented pak: note: half$marker$pak"))
        assertEquals("7:30 snack", ChangeReply.legacy("Change the 7:30 snack: half$marker$pak")?.change?.title)
    }

    @Test fun `FU-12 an old message whose Change start I had rewritten still shows no ID`() {
        val old = ChangeReply.legacy("please make that pak 2$marker$pak")
        assertEquals("please make that pak 2", old?.words)
        assertEquals(listOf(pak), old?.change?.ids)
        assertEquals("Logged items", old?.change?.title)
    }

    @Test fun `FU-12 a near miss is left as typed`() {
        for (text in listOf("", "make it 2", "Change the Invented pak: make it 2",
            "Change the Invented pak: make it 2\n\nselected entry reference(s): $pak",
            "Change the Invented pak: make it 2\n\nSelected entry references: $pak",
            "Change the Invented pak: make it 2$marker",
            "Change the Invented pak: make it 2${marker}the second one",
            "Change the Invented pak: make it 2$marker${pak.dropLast(1)}")) {
            assertNull(text, ChangeReply.legacy(text))
            assertEquals(text, ChangeReply.withoutReference(text))
        }
        assertNull(ChangeReply.legacy(null))
    }

    @Test fun `FU-12 a search excerpt hides only the reference part`() {
        assertEquals("Change the Invented pak: make it 2",
            ChangeReply.withoutReference("Change the Invented pak: make it 2$marker$pak, $dal").trim())
    }
}
