package com.piyushdoorwar.ahaarly.core.usage

import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.MyFoodMatcher
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LookupsTest {
    private val today = LocalDate.of(2026, 12, 6)
    private fun food(id: String, name: String, brand: String? = null, aliases: List<String> = emptyList()) =
        FoodReference(id, MyFood(name = name, brand = brand, aliases = aliases, portion = 1.0, unit = "cup"))

    @Test fun `LT-01 ranges end today and are capped`() {
        assertEquals(LocalDate.of(2026, 11, 23)..today, Lookups.range("2026-11-01", "2026-12-20", today, 14))
        assertEquals(LocalDate.of(2026, 12, 3)..LocalDate.of(2026, 12, 3), Lookups.range("2026-12-03", null, today, 14))
        assertNull(Lookups.range("2026-12-09", "2026-12-10", today, 14))
        assertNull(Lookups.range("yesterday", null, today, 14))
    }

    @Test fun `LT-01a malformed non-strict lookup arguments do not parse as valid`() {
        val malformed = Json.parseToJsonElement(
            """{"query":["saved food"],"kinds":["steps",1],"from":{"date":"2026-12-01"}}""",
        ).jsonObject
        assertNull(Lookups.text(malformed, "query"))
        assertNull(Lookups.text(malformed, "from"))
        assertNull(Lookups.strings(malformed, "kinds"))
        assertEquals(listOf("steps", "weight"), Lookups.strings(
            Json.parseToJsonElement("""{"kinds":["steps","weight"]}""").jsonObject, "kinds",
        ))
    }

    @Test fun `LT-03 long results are trimmed`() {
        assertTrue(Lookups.trim("x".repeat(9000)).length <= Lookups.RESULT_LIMIT)
        assertEquals("short", Lookups.trim("short"))
    }

    @Test fun `LT-01 search ranks shared tokens and aliases`() {
        val foods = listOf(
            food("aaaaaaaa-1", "Invented latte", "Fixture Cafe"),
            food("bbbbbbbb-2", "Invented oat bar", aliases = listOf("granola bar")),
            food("cccccccc-3", "Invented rice bowl"),
        )
        assertEquals(listOf("bbbbbbbb-2"), MyFoodMatcher.search(foods, "granola").map { it.id })
        assertEquals("aaaaaaaa-1", MyFoodMatcher.search(foods, "fixture cafe latte").first().id)
        assertTrue(MyFoodMatcher.search(foods, "pizza").isEmpty())
    }

    @Test fun `LT-05 short refs resolve back to one food`() {
        val foods = listOf(food("abcdefgh-1111", "Invented latte"), food("abcdefgh-2222", "Invented tea"), food("zyxwvuts-3333", "Invented dal"))
        assertEquals("zyxwvuts", MyFoodMatcher.ref("zyxwvuts-3333"))
        assertEquals("zyxwvuts-3333", MyFoodMatcher.resolve(foods, "zyxwvuts")?.id)
        assertEquals("abcdefgh-2222", MyFoodMatcher.resolve(foods, "abcdefgh-2222")?.id)
        assertNull(MyFoodMatcher.resolve(foods, "abcdefgh")) // ambiguous
        assertTrue(MyFoodMatcher.contextLine(foods[2]).startsWith("zyxwvuts | Invented dal"))
    }
}
