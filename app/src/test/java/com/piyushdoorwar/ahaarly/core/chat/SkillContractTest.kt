package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.proposal.ProposalParser
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SkillContractTest {
    private fun schema(name: String): JsonObject =
        Json.parseToJsonElement(RequestPlan.toolSchema(File("src/main/assets/$name.json").readText())).jsonObject

    /** Counts union-typed and optional parameters the way CL-05c and SK-24 define them. */
    private fun budget(element: JsonElement?): Pair<Int, Int> {
        val node = element as? JsonObject ?: return 0 to 0
        var unions = 0
        var optional = 0
        val required = (node["required"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty().toSet()
        (node["properties"] as? JsonObject)?.forEach { (key, value) ->
            val property = value.jsonObject
            if (property["type"] is JsonArray || "anyOf" in property) unions++
            if (key !in required) optional++
            val (u, o) = budget(property)
            unions += u
            optional += o
        }
        val (u, o) = budget(node["items"])
        return unions + u to optional + o
    }

    private fun requestBudget(tools: List<String>): Pair<Int, Int> = tools.filter {
        schema(it)["strict"]?.jsonPrimitive?.content == "true"
    }.map { budget(schema(it)["input_schema"]) }
        .fold(0 to 0) { total, next -> total.first + next.first to total.second + next.second }

    @Test
    fun `SK-60 show food reuses query without increasing strict parameter budget`() {
        val input = schema(RequestPlan.APP_ACTION_TOOL).getValue("input_schema").jsonObject
        assertEquals(setOf("type", "date", "entry_id", "message_id", "query", "screen", "name",
            // SK-68: edit_drink's own fields; the tool stays non-strict, so they cost no strict budget.
            "volume_ml", "food_date", "consumed_at_local"),
            input.getValue("properties").jsonObject.keys)
        assertTrue(input.getValue("properties").jsonObject.getValue("type").jsonObject
            .getValue("enum").jsonArray.any { it.jsonPrimitive.content == "show_food" })
    }

    @Test
    fun `CL-05e only the food proposal is strict in the food chat`() {
        // CL-05f: the API's compiled grammar limit leaves room for one strict food-chat tool with the PK-06 label.
        val strict = setOf(RequestPlan.PROPOSAL_TOOL)
        val lookups = setOf("search_my_foods", "get_food_log", "get_health_data", "get_week_digest")
        val validatedByApp = setOf(RequestPlan.APP_ACTION_TOOL, ChoiceQuestion.TOOL)
        assertTrue(strict.all { schema(it)["strict"]?.jsonPrimitive?.content == "true" })
        assertTrue((lookups + validatedByApp).all { schema(it)["strict"]?.jsonPrimitive?.content == "false" })
        assertEquals(strict, RequestPlan.logToolNames.filter { schema(it)["strict"]?.jsonPrimitive?.content == "true" }.toSet())
        assertTrue(lookups.all { schema(it)["input_schema"] is JsonObject })
    }

    @Test
    fun `SK-24 the food chat stays within the strict schema limits`() {
        val (unions, optional) = requestBudget(RequestPlan.logToolNames)
        assertTrue("unions $unions", unions <= 16)
        assertTrue("optional $optional", optional <= 24)
    }

    @Test
    fun `SK-24 the My Foods chat stays within the strict schema limits`() {
        val (unions, optional) = requestBudget(RequestPlan.editorToolNames)
        assertTrue("unions $unions", unions <= 16)
        assertTrue("optional $optional", optional <= 24)
    }

    @Test
    fun `SK-50 replaces_entry_id is required and nullable and edits preserve logged precision`() {
        val input = schema(RequestPlan.PROPOSAL_TOOL).getValue("input_schema").jsonObject
        val properties = input.getValue("properties").jsonObject
        val item = properties.getValue("items").jsonObject.getValue("items").jsonObject
        assertEquals("boolean", properties.getValue("replaces_open_proposal").jsonObject.getValue("type").jsonPrimitive.content)
        assertEquals(listOf("string", "null"), item.getValue("properties").jsonObject.getValue("replaces_entry_id").jsonObject
            .getValue("type").jsonArray.map { it.jsonPrimitive.content })
        assertTrue(input.getValue("required").jsonArray.any { it.jsonPrimitive.content == "replaces_open_proposal" })
        assertTrue(item.getValue("required").jsonArray.any { it.jsonPrimitive.content == "replaces_entry_id" })
        val patch = """{"replaces_open_proposal":true,"items":[{"name":"Invented roti","quantity":2,"unit":"roti",
            "meal_type":"lunch","kcal":123.456,"protein_g":1,"carbs_g":1,"fat_g":1,"confidence":"high",
            "extra_nutrients":[],"replaces_entry_id":"logged-roti"}]}"""
        assertTrue(ProposalParser.replacesOpenProposal(patch))
        assertEquals("logged-roti", ProposalParser.parse(patch).single().replacesEntryId)
        assertEquals(123.456, requireNotNull(ProposalParser.parse(patch).single().kcal), 1e-9)
        val addition = patch.replace("\"logged-roti\"", "null").replace("\"replaces_open_proposal\":true,", "")
        assertEquals(null, ProposalParser.parse(addition).single().replacesEntryId)
    }

    @Test
    fun `SK-12 every drink states its volume`() {
        val drink = schema(RequestPlan.PROPOSAL_TOOL)["input_schema"]!!.jsonObject["properties"]!!.jsonObject["drinks"]!!
            .jsonObject["items"]!!.jsonObject
        assertTrue("volume_ml" in drink["required"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun `SK-11 parser errors name the item and field`() {
        val input = """{"items":[{"name":"Invented bowl","quantity":0,"unit":"bowl","meal_type":"lunch","kcal":1,"protein_g":1,
            "carbs_g":1,"fat_g":1,"fiber_g":null,"extra_nutrients":[],"confidence":"high","my_food_id":null,"eaten_at_local":null,
            "note":null,"food_date":null,"brand":null,"product_size":null}],"drinks":[]}"""
        try {
            ProposalParser.parse(input)
            fail("expected a rejection")
        } catch (e: IllegalArgumentException) {
            assertEquals("items[0].quantity: must be above 0", e.message)
        }
    }

    @Test
    fun `SK-04 SK-05 error results list reasons and switch to asking on the last one`() {
        val retry = Json.parseToJsonElement(SkillLimits.errorResult(listOf("drinks[0].volume_ml: missing"), stop = false)).jsonObject
        assertEquals("rejected", retry["status"]!!.jsonPrimitive.content)
        assertEquals("drinks[0].volume_ml: missing", retry["errors"]!!.jsonArray.single().jsonPrimitive.content)
        assertTrue(retry["next"]!!.jsonPrimitive.content.contains("call the tool again"))
        val stop = Json.parseToJsonElement(SkillLimits.errorResult(listOf("x"), stop = true)).jsonObject
        assertTrue(stop["next"]!!.jsonPrimitive.content.startsWith("Do not call this tool again"))
    }

    private fun properties(name: String): JsonObject =
        schema(name).getValue("input_schema").jsonObject.getValue("properties").jsonObject

    private fun types(property: JsonElement): List<String> = when (val type = property.jsonObject["type"]) {
        is JsonArray -> type.map { it.jsonPrimitive.content }
        null -> emptyList()
        else -> listOf(type.jsonPrimitive.content)
    }

    @Test
    fun `SK-01 strict tools leave a field optional only where its absence has one meaning`() {
        val optional = mutableListOf<String>()
        fun walk(tool: String, node: JsonObject, path: String) {
            val required = (node["required"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty().toSet()
            (node["properties"] as? JsonObject)?.forEach { (key, value) ->
                if (key !in required) optional += "$tool:$path$key"
                walk(tool, value.jsonObject, "$path$key.")
            }
            (node["items"] as? JsonObject)?.let { walk(tool, it, "$path[].") }
        }
        (RequestPlan.logToolNames.filter { schema(it)["strict"]?.jsonPrimitive?.content == "true" } + RequestPlan.editorToolNames).distinct()
            .forEach { walk(it, schema(it).getValue("input_schema").jsonObject, "") }
        // Each one has a single meaning when absent: no link, default day/time, inapplicable action, or unread label fact.
        assertEquals(setOf(
            "propose_food_entries:drinks.[].my_bottle_fraction", "propose_food_entries:drinks.[].food_item_index",
            "propose_food_entries:drinks.[].existing_food_id", "propose_food_entries:drinks.[].food_date",
            "propose_food_entries:drinks.[].consumed_at_local",
            "propose_food_entries:items.[].label",
            "propose_food_entries:items.[].label.name", "propose_food_entries:items.[].label.brand",
            "propose_food_entries:items.[].label.pack_size", "propose_food_entries:items.[].label.serving_size",
            "propose_food_entries:items.[].label.basis", "propose_food_entries:items.[].label.per_100",
            "propose_food_entries:items.[].label.ingredients", "propose_food_entries:items.[].label.fssai",
        ), optional.toSet())
    }

    @Test
    fun `SK-15 draft_my_food requires nullable macros and a packaged flag`() {
        val input = schema(RequestPlan.MY_FOOD_TOOL).getValue("input_schema").jsonObject
        val required = input.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet()
        val fields = properties(RequestPlan.MY_FOOD_TOOL)
        listOf("kcal", "protein_g", "carbs_g", "fat_g").forEach {
            assertTrue(it in required)
            assertEquals(listOf("number", "null"), types(fields.getValue(it)))
        }
        assertTrue("packaged" in required)
        assertEquals(listOf("boolean"), types(fields.getValue("packaged")))
        // SK-65: a required nullable boolean classifies the food as a fluid.
        assertTrue("counts_as_fluid" in required)
        assertEquals(listOf("boolean", "null"), types(fields.getValue("counts_as_fluid")))
        mapOf("name" to "string", "portion" to "number", "unit" to "string").forEach { (field, type) ->
            assertTrue(field in required)
            assertEquals(listOf(type), types(fields.getValue(field)))
        }
    }

    @Test
    fun `SK-21 open_screen offers exactly the listed screens`() {
        val screen = properties(RequestPlan.APP_ACTION_TOOL).getValue("screen").jsonObject
        assertEquals(listOf("dashboard", "food_log", "my_foods", "barcode_scanner", "drinks", "settings", "profile"),
            screen.getValue("enum").jsonArray.map { it.jsonPrimitive.content })
        val action = Json.decodeFromString<RequestedAction>("""{"type":"open_screen","screen":"drinks","date":"2026-12-07"}""")
        assertEquals("drinks", action.screen)
        assertEquals("2026-12-07", action.date)
    }

    @Test
    fun `SK-40 ask_choice requires a question, multi and two to six labelled options`() {
        val input = schema(ChoiceQuestion.TOOL).getValue("input_schema").jsonObject
        assertEquals(setOf("question", "multi", "options"), input.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet())
        val fields = properties(ChoiceQuestion.TOOL)
        assertEquals(listOf("string"), types(fields.getValue("question")))
        assertEquals(listOf("boolean"), types(fields.getValue("multi")))
        val option = fields.getValue("options").jsonObject.getValue("items").jsonObject
        assertEquals(setOf("label", "value"), option.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet())
        assertEquals("false", schema(ChoiceQuestion.TOOL).getValue("strict").jsonPrimitive.content)
    }

    @Test fun `PK-06 label schema remains optional nullable with app-checked nutrient keys`() {
        val item = properties(RequestPlan.PROPOSAL_TOOL).getValue("items").jsonObject
            .getValue("items").jsonObject
        val label = item.getValue("properties").jsonObject.getValue("label").jsonObject
        assertEquals(listOf("object", "null"), types(label))
        assertTrue("label" !in item.getValue("required").jsonArray.map { it.jsonPrimitive.content })
        assertEquals("false", label.getValue("additionalProperties").jsonPrimitive.content)
        val nutrients = label.getValue("properties").jsonObject.getValue("per_100").jsonObject
            .getValue("items").jsonObject
        // CL-05f: a second nested nutrient enum exceeded the API grammar limit; labelProblems checks keys.
        val nutrient = nutrients.getValue("properties").jsonObject.getValue("nutrient").jsonObject
        assertEquals("string", nutrient.getValue("type").jsonPrimitive.content)
        assertTrue("enum" !in nutrient)
    }

    @Test fun `LR-07 food chat fallback derives only strict flag from pinned editor schema`() {
        val asset = File("src/main/assets/${RequestPlan.LABEL_PHOTO_TOOL}.json").readText()
        val regular = schema(RequestPlan.LABEL_PHOTO_TOOL)
        val variant = Json.parseToJsonElement(RequestPlan.labelPhotoChatSchema(asset)).jsonObject
        assertEquals("false", variant.getValue("strict").jsonPrimitive.content)
        assertEquals(regular - "strict", variant - "strict")
    }

    @Test fun `LR-07 request label photo has one strict required reason`() {
        val tool = schema(RequestPlan.LABEL_PHOTO_TOOL)
        assertEquals("true", tool.getValue("strict").jsonPrimitive.content)
        val input = tool.getValue("input_schema").jsonObject
        assertEquals(setOf("reason"), input.getValue("properties").jsonObject.keys)
        assertEquals(listOf("reason"), input.getValue("required").jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("string"), types(input.getValue("properties").jsonObject.getValue("reason")))
    }
}
