package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPolicyTest {
    @Test fun `CL-01 CL-20e the instruction and profile blocks have explicit cache breakpoints`() {
        val system = RequestPlan.system("Profile", "A saved food")
        assertEquals(3, system.size)
        assertEquals(listOf(true, true, false), system.map { "cache_control" in it.jsonObject })
        assertTrue(system[1].jsonObject.getValue("text").jsonPrimitive.content.endsWith("Profile"))
        assertTrue(system[2].jsonObject.getValue("text").jsonPrimitive.content.endsWith("A saved food"))
    }

    @Test fun `tool schemas never pair a type list with an enum`() {
        // The API rejects {"type": ["string", "null"], "enum": [...]}; nullable enums use anyOf.
        fun walk(element: kotlinx.serialization.json.JsonElement): Unit = when (element) {
            is kotlinx.serialization.json.JsonObject -> {
                assertFalse(element["type"] is kotlinx.serialization.json.JsonArray && "enum" in element)
                element.values.forEach(::walk)
            }
            is kotlinx.serialization.json.JsonArray -> element.forEach(::walk)
            else -> Unit
        }
        java.io.File("src/main/assets").listFiles { file -> file.extension == "json" }.orEmpty().also {
            assertTrue(it.isNotEmpty())
        }.forEach { walk(Json.parseToJsonElement(RequestPlan.toolSchema(it.readText()))) }
    }

    @Test fun `CL-05c strict schemas in one request stay within the API limits`() {
        // Union-typed and optional parameters are counted across every strict tool sent together.
        fun counts(element: kotlinx.serialization.json.JsonElement): Pair<Int, Int> = when (element) {
            is kotlinx.serialization.json.JsonObject -> {
                val required = element["required"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty().toSet()
                val properties = element["properties"]?.jsonObject.orEmpty()
                val own = properties.entries.fold(0 to 0) { (unions, optional), (name, schema) ->
                    val field = schema.jsonObject
                    val union = field["type"] is kotlinx.serialization.json.JsonArray || "anyOf" in field
                    (unions + if (union) 1 else 0) to (optional + if (name in required) 0 else 1)
                }
                element.values.map(::counts).fold(own) { a, b -> (a.first + b.first) to (a.second + b.second) }
            }
            is kotlinx.serialization.json.JsonArray ->
                element.map(::counts).fold(0 to 0) { a, b -> (a.first + b.first) to (a.second + b.second) }
            else -> 0 to 0
        }
        fun schema(name: String) = Json.parseToJsonElement(
            RequestPlan.toolSchema(java.io.File("src/main/assets/$name.json").readText()),
        ).jsonObject
        val chat = listOf(RequestPlan.PROPOSAL_TOOL, RequestPlan.APP_ACTION_TOOL) +
            com.piyushdoorwar.ahaarly.core.lookup.Lookups.names
        val editor = listOf(RequestPlan.MY_FOOD_TOOL)
        listOf(chat, editor).forEach { names ->
            val strict = names.map(::schema).filter { it["strict"]?.jsonPrimitive?.content == "true" }
            val (unions, optional) = strict.map { counts(it.getValue("input_schema")) }
                .fold(0 to 0) { a, b -> (a.first + b.first) to (a.second + b.second) }
            assertTrue("$names: $unions union-typed parameters", unions <= 16)
            assertTrue("$names: $optional optional parameters", optional <= 24)
            assertTrue(strict.size <= 20)
        }
    }

    @Test fun `a drink or app action with omitted optional fields parses as null`() {
        val drink = com.piyushdoorwar.ahaarly.core.proposal.ProposalParser.drinks(
            """{"items":[],"drinks":[{"name":"Water","plain_water":true,"volume_ml":250}]}""",
        ).single()
        assertEquals(250.0, drink.volume_ml!!, 0.0)
        assertEquals(null, drink.food_date)
        assertEquals(null, drink.my_bottle_fraction)
        val action = Json.decodeFromString<RequestedAction>("""{"type":"show_log"}""")
        assertEquals(null, action.date)
        assertEquals(null, action.query)
    }

    @Test fun `spec 14 title clean-up removes quotes, labels, punctuation and emoji`() {
        assertEquals("Millet bowl lunch", ChatTitle.clean("\"Millet bowl lunch.\""))
        assertEquals("Weekend snacks", ChatTitle.clean("Title: Weekend snacks!\nMore text"))
        assertEquals("Invented oat bar", ChatTitle.clean("Invented oat bar \uD83C\uDF6A"))
        assertEquals(null, ChatTitle.clean("  \n \"\" "))
        val long = ChatTitle.clean("An invented and very long title about several breakfast bowls")
        assertTrue(long!!.length <= ChatTitle.MAX_LENGTH)
        assertFalse(long.endsWith(" "))
    }

    @Test fun `spec 14 title transcript keeps the newest text`() {
        val text = ChatTitle.transcript(listOf(true to "x".repeat(5000), false to "An invented reply"))
        assertTrue(text.length <= 4000)
        assertTrue(text.endsWith("Assistant: An invented reply"))
    }

    @Test fun `a photo-only message carries no empty text block`() {
        val blocks = RequestPlan.textBlocks("Current editable draft:\n{}", "", "  ")
        assertEquals(1, blocks.size)
        assertTrue(blocks.all { it.getValue("text").jsonPrimitive.content.isNotBlank() })
    }

    @Test fun `CL-05a enum comes from the catalog with stable order`() {
        val template = """{"enum":["__NUTRIENT_KEYS__"]}"""
        val compiled = RequestPlan.toolSchema(template)
        val keys = Json.parseToJsonElement(compiled).jsonObject.getValue("enum").jsonArray
        assertEquals(NutrientCatalog.extras.map { it.key }, keys.map { it.jsonPrimitive.content })
        assertEquals(compiled, RequestPlan.toolSchema(template))
    }

    @Test fun `a stable saved food catalog is included in the cache prefix`() {
        val stable = RequestPlan.system(myFoods = "saved-id", stableFoods = true)
        val variable = RequestPlan.system(myFoods = "saved-id", stableFoods = false)
        assertTrue("cache_control" in stable[2].jsonObject)
        assertFalse("cache_control" in variable[2].jsonObject)
    }

    @Test fun `DC-11 downscales the long edge without enlarging small images`() {
        assertEquals(1568 to 882, PhotoPolicy.dimensions(4000, 2250))
        assertEquals(300 to 1568, PhotoPolicy.dimensions(600, 3136))
        assertEquals(1 to 1568, PhotoPolicy.dimensions(1, 8000))
        assertEquals(800 to 500, PhotoPolicy.dimensions(800, 500))
    }

    @Test fun `DC-14 expires by food day and keep forever overrides age`() {
        val today = LocalDate.of(2026, 12, 6)
        assertTrue(PhotoPolicy.expired(today.minusDays(31), today, 30))
        assertFalse(PhotoPolicy.expired(today.minusDays(30), today, 30))
        assertFalse(PhotoPolicy.expired(today.minusYears(1), today, PhotoPolicy.KEEP_FOREVER))
    }

    @Test fun `DC-13 explicit early hours belong to the end of the chosen day`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val day = LocalDate.of(2026, 12, 5)
        val now = Instant.parse("2026-12-06T06:00:00Z")
        assertEquals("2026-12-06T02:00+05:30[Asia/Kolkata]",
            EntryTime.resolve(day, LocalTime.of(2, 0), MealType.SNACK, now, zone).toString())
        assertEquals(LocalTime.of(8, 30), EntryTime.resolve(day, null, MealType.BREAKFAST, now, zone).toLocalTime())
        assertEquals(now, EntryTime.resolve(day.plusDays(1), null, MealType.BREAKFAST, now, zone).toInstant())
    }

    @Test fun `QR-12 a thumbnail is decoded at the size it is drawn`() {
        assertEquals(400 to 300, PhotoPolicy.coverSize(1568, 1176, 300))
        assertEquals(300 to 400, PhotoPolicy.coverSize(1176, 1568, 300))
        assertEquals("never enlarged", 200 to 150, PhotoPolicy.coverSize(200, 150, 300))
        assertEquals("a long strip still covers the square", 100 to 1568, PhotoPolicy.coverSize(100, 1568, 300))
    }
}
