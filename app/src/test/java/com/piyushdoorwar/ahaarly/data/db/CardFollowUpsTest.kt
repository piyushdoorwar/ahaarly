package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class CardFollowUpsTest {
    private val original = FoodEntry(
        id = "source", date = "2026-12-08", eaten_at = 1796715000000L, eaten_at_offset = 19800,
        meal_type = "lunch", name = "Invented meal", brand = null, quantity = 2.0, unit = "piece",
        kcal = 240.0, protein_g = 4.0, carbs_g = 36.0, fat_g = 6.0, fiber_g = 2.0,
        nutrients = """{"sodium":4.275}""", confidence = "high", note = null,
        status = "synced", proposal_message_id = "old-proposal", hc_record_id = "old-health-record",
        hc_version = 3, synced_at = 10L, created_at = 15L, updated_at = 20L,
    )
    private val now = ZonedDateTime.parse("2026-12-10T02:30:00+05:30[Asia/Kolkata]")
    private val day = LocalDate.parse("2026-12-07")
    private val linked = DrinkEntry("old-drink", original.date, original.eaten_at, original.eaten_at_offset,
        "Invented drink", false, 200.0, original.id, "old-proposal", DRINK_SYNCED, 4L, true)

    @Test fun `FU-03 prefills change and keeps existing draft plus selected refs`() {
        assertEquals("Change the Invented meal: make it dinner\n\nSelected entry reference(s): source",
            changeDraft(listOf("source"), "Invented meal", "make it dinner"))
        assertEquals("Change my portion\n\nSelected entry reference(s): a, b",
            changeDraft(listOf("a", "b"), null, "my portion"))
    }

    @Test fun `FU-04 copy keeps nutrition and rewires linked drink with fresh identities`() {
        val ids = listOf("new-food", "new-drink").iterator()
        val copy = copyForReview(listOf(original), listOf(linked), "new-proposal", day, now) { ids.next() }
        val food = copy.foods.single()
        val fluid = copy.drinks.single()
        assertEquals(original.foodItem().allValues(), food.foodItem().allValues())
        assertEquals("new-food", food.id)
        assertEquals("new-proposal", food.proposal_message_id)
        assertEquals("proposed", food.status)
        assertNull(food.hc_record_id)
        assertNull(food.synced_at)
        assertNull(food.edit_snapshot)
        assertEquals(1L, food.hc_version)
        assertEquals(day, DayBoundary.dayOf(Instant.ofEpochMilli(food.eaten_at), now.zone))
        assertEquals(now.toLocalTime(), Instant.ofEpochMilli(food.eaten_at).atZone(now.zone).toLocalTime())
        assertEquals("new-drink", fluid.id)
        assertEquals(food.id, fluid.foodEntryId)
        assertEquals(DRINK_PROPOSED, fluid.status)
        assertEquals(200.0, fluid.volumeMl, 0.0)
        assertEquals(1L, fluid.syncVersion)
        assertFalse(fluid.mayBeSynced)
        assertEquals("synced", original.status)
    }

    @Test fun `FU-04 local turn preserves CL-08 tool identity and proposal status`() {
        val copy = copyForReview(listOf(original), emptyList(), "new-proposal", day, now) { "new-food" }
        val label = copiedFromLabel(listOf(original.date))
        assertEquals("Copied from Tue 8 Dec", label)
        val blocks = copyProposalBlocks("new-proposal", label, copy)
        val tool = blocks[1].jsonObject
        assertEquals("propose_food_entries", tool["name"]?.jsonPrimitive?.content)
        assertEquals("toolu_copy_newproposal", tool["id"]?.jsonPrimitive?.content)
        assertEquals("false", tool.getValue("input").jsonObject["replaces_open_proposal"]?.jsonPrimitive?.content)
        assertEquals(1, tool.getValue("input").jsonObject.getValue("items").jsonArray.size)
        assertEquals("pending", proposalStatus(copy.foods, copy.drinks, null))
        assertTrue(ChatMessage("new-proposal", day.toString(), "assistant", label,
            api_content = blocks.toString(), created_at = 1L).isCopiedReply())
        assertFalse(ChatMessage("other", day.toString(), "assistant", "toolu_copy_example",
            api_content = """[{"type":"text","text":"toolu_copy_example"}]""", created_at = 1L).isCopiedReply())
    }
}
