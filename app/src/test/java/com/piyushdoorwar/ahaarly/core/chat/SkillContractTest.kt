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
    fun `CL-05e only read-only lookup tools are non-strict`() {
        val strict = setOf(RequestPlan.PROPOSAL_TOOL, RequestPlan.APP_ACTION_TOOL, ChoiceQuestion.TOOL)
        val lookups = setOf("search_my_foods", "get_food_log", "get_health_data")
        assertTrue(strict.all { schema(it)["strict"]?.jsonPrimitive?.content == "true" })
        assertTrue(lookups.all { schema(it)["strict"]?.jsonPrimitive?.content == "false" })
        assertTrue(lookups.all { schema(it)["input_schema"] is JsonObject })
    }

    @Test
    fun `SK-24 the food chat stays within the strict schema limits`() {
        val (unions, optional) = requestBudget(
            listOf(RequestPlan.PROPOSAL_TOOL, RequestPlan.APP_ACTION_TOOL, ChoiceQuestion.TOOL, "search_my_foods", "get_food_log",
                "get_health_data"),
        )
        assertTrue("unions $unions", unions <= 16)
        assertTrue("optional $optional", optional <= 24)
    }

    @Test
    fun `SK-24 the My Foods chat stays within the strict schema limits`() {
        val (unions, optional) = requestBudget(listOf(RequestPlan.MY_FOOD_TOOL, ChoiceQuestion.TOOL))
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
        assertTrue(input.getValue("required").jsonArray.none { it.jsonPrimitive.content == "replaces_open_proposal" })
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
}
