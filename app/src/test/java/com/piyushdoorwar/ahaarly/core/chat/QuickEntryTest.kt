package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.QUICK_REPLY
import com.piyushdoorwar.ahaarly.data.db.isReportableAiReply
import java.time.LocalTime
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class QuickEntryTest {
    private val roti = FoodReference("roti", MyFood(name = "Roti", aliases = listOf("chapati"), portion = 1.0,
        unit = "piece", nutrients = mapOf("kcal" to 100.0, "protein_g" to 3.0, "carbs_g" to 18.0, "fat_g" to 2.0)))
    private fun read(text: String, foods: List<FoodReference> = listOf(roti), bottle: Double? = 800.0) =
        QuickEntry.read(text, foods, 250.0, bottle)
    @Test fun `QE-02 water words, units, fractions and presets`() {
        for ((text, expected) in listOf("250 ml water" to 250.0, "1 L pani" to 1000.0,
            "one glass paani" to 250.0, "2 glasses of water" to 500.0, "my bottle" to 800.0, "half a bottle" to 400.0,
            "½ bottle" to 400.0, "1/2 bottle" to 400.0, "quarter bottle" to 200.0,
            "dedh glass water" to 375.0, "dhai glass water" to 625.0, "I drank 250 millilitres water" to 250.0)) {
            assertEquals(text, QuickRead(listOf(QuickItem.Water(expected)), true), read(text))
        }
        assertFalse(read("my bottle", bottle = null).complete)
        assertFalse(read("100001 ml water").complete)
        assertFalse(read("250 ml juice").complete)
        assertFalse(read("1 cup water").complete)
    }
    @Test fun `QE-02a command verbs are fillers but the rest must still be understood`() {
        for (text in listOf("add 250 ml water", "Add 250 ml water", "log 1 glass water", "please add 250 ml water",
            "i just had 250 ml water", "drink 1 l water", "add just 250 ml water")) {
            assertEquals(text, QuickRead(listOf(QuickItem.Water(if (text.contains("1 l")) 1000.0 else if (text.contains("glass")) 250.0 else 250.0)), true), read(text))
        }
        assertEquals(1, read("log 2 chapati").items.size)
        assertTrue(read("log 2 chapati").complete)
        assertFalse(read("add some water").complete)
        assertFalse(read("add rajma chawal").complete)
        assertFalse(read("add").complete)
        assertFalse(read("add 250 ml juice").complete)
    }
    @Test fun `QE-02 QE-03 stated numbers, meal words and a mixed meal`() {
        val item = read("dinner 550 cal, 30 g protein, 60 g carbs").items.single() as QuickItem.Food
        assertEquals(MealType.DINNER, item.meal)
        assertEquals(mapOf("kcal" to 550.0, "protein_g" to 30.0, "carbs_g" to 60.0), item.values)
        val mixed = read("breakfast 2 chapati and 1 glass water")
        assertTrue(mixed.complete)
        assertEquals(2, mixed.items.size)
        val food = mixed.items.first() as QuickItem.Food
        assertEquals(MealType.BREAKFAST, food.meal)
        assertEquals(200.0, food.values.getValue("kcal"), 0.0)
        assertFalse(read("dinner 600 kcal, 10 g protein, 20 g protein").complete)
        assertFalse(read("30 g protein").complete)
    }
    @Test fun `QE-01 preserves an explicit time and the selected food day`() {
        val now = ZonedDateTime.parse("2026-12-10T12:00+05:30[Asia/Kolkata]")
        val earlier = now.toLocalDate().minusDays(1)
        val water = read("at 9 pm 250 ml water").items.single()
        assertEquals(LocalTime.of(21, 0), water.time)
        assertEquals(earlier, water.loggedAt(earlier, now).toLocalDate())
        val roti = read("breakfast 2 roti at 3:15 am").items.single()
        assertEquals("DC-13", earlier, roti.loggedAt(earlier, now).toLocalDate())
        assertEquals(LocalTime.of(3, 15), roti.loggedAt(earlier, now).toLocalTime())
        assertEquals(LocalTime.of(8, 30), read("breakfast 2 roti").items.single().loggedAt(earlier, now).toLocalTime())
        assertFalse(read("250 ml water at 25:30").complete)
        assertFalse(read("250 ml water at 9").complete)
    }

    @Test fun `NC-07 just had, just ate and just drank mean now, and other uses of just do not`() {
        for (text in listOf("I just had 250 ml water", "Just ate 2 roti", "i just drank a glass of water")) assertTrue(text, QuickEntry.saysJustNow(text))
        for (text in listOf("250 ml water", "I had 2 roti", "just 2 roti", "add just 250 ml water", "adjust had")) assertFalse(text, QuickEntry.saysJustNow(text))
    }

    @Test fun `RP-01 local help, quick proposals and Log again copies cannot be reported as AI replies`() {
        val reply = ChatMessage("reply", "2026-12-10", "assistant", "Example", api_content = "[{}]", created_at = 0)
        assertTrue(reply.isReportableAiReply())
        assertFalse(reply.copy(api_content = "[]").isReportableAiReply())
        assertFalse(reply.copy(text = QUICK_REPLY, api_content = """[{"id":"toolu_local_reply"}]""").isReportableAiReply())
        assertFalse(reply.copy(role = "user").isReportableAiReply())
        assertFalse(reply.copy(text = "Copied from Tue 8 Dec",
            api_content = """[{"type":"tool_use","id":"toolu_copy_reply","name":"propose_food_entries","input":{}}]""").isReportableAiReply())
    }
    @Test fun `saved food card portion retains the chosen product variant`() {
        val first = roti.copy(id = "first", food = roti.food.copy(name = "Oats", brand = "Brand A", size = "500 g", portion = 100.0, unit = "g"))
        val second = first.copy(id = "second", food = first.food.copy(brand = "Brand B", nutrients = first.food.nutrients + ("kcal" to 200.0)))
        val library = listOf(first, second)
        assertFalse(read("100 g Oats", library).complete)
        val result = read(second.food.claudeServing + " " + second.food.label, library)
        assertTrue(result.complete)
        val item = result.items.single() as QuickItem.Food
        assertEquals(second, item.saved)
        assertEquals(200.0, item.values.getValue("kcal"), 0.0)
        assertFalse(read(second.food.claudeServing + " " + second.food.label,
            library + second.copy(id = "duplicate")).complete)
    }

    @Test fun `QE-03 ambiguous or unsupported text never creates a complete read`() {
        assertFalse(read("2 roti", listOf(roti, roti.copy(id = "second"))).complete)
        assertFalse(read("roti").complete)
        assertFalse(read("actually 3").complete)
        assertFalse(read("2 roti and rajma chawal at a wedding").complete)
        assertFalse(read("2 roti and").complete)
        assertFalse(read("100 g roti").complete)
        assertEquals(1, read("250 ml water and unknown").items.size)
        assertTrue(QuickEntry.examples(listOf(roti), 250.0, null).all { read(it).complete })
    }

    @Test fun `QE-04 help says nothing was logged, what was read and examples that read without AI`() {
        val partial = read("250 ml water and unknown")
        assertFalse(partial.complete)
        val examples = QuickEntry.examples(listOf(roti), 250.0, null)
        val help = QuickEntry.help(partial, examples)
        assertTrue(help.contains("Nothing was logged"))
        assertTrue(help.contains("I understood: Water"))
        assertTrue(examples.isNotEmpty())
        examples.forEach { assertTrue(help.contains(it)); assertTrue(read(it).complete) }
    }
}
