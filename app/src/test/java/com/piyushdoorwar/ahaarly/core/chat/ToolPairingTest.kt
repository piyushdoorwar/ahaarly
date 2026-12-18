package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolPairingTest {
    private fun msg(json: String): JsonObject = Json.parseToJsonElement(json).jsonObject

    private fun user(vararg blocks: String) = msg("""{"role":"user","content":[${blocks.joinToString(",")}]}""")
    private fun assistant(vararg blocks: String) = msg("""{"role":"assistant","content":[${blocks.joinToString(",")}]}""")
    private fun call(id: String) = """{"type":"tool_use","id":"$id","name":"propose_food_entries","input":{}}"""
    private fun result(id: String) = """{"type":"tool_result","tool_use_id":"$id","content":"Logged."}"""
    private fun text(value: String) = """{"type":"text","text":"$value"}"""

    private val valid = listOf(
        user(text("Invented millet bowl")),
        assistant(text("Here it is."), call("toolu_a")),
        user(result("toolu_a"), text("And invented lentil soup")),
        assistant(call("toolu_b")),
        user(result("toolu_b"), text("Thanks")),
    )

    @Test fun `CL-08a a valid conversation has no problems and is sent unchanged`() {
        assertEquals(emptyList<String>(), ToolPairing.problems(valid))
        val repaired = ToolPairing.repair(valid)
        assertEquals(valid, repaired)
        valid.indices.forEach { assertSame(valid[it], repaired[it]) }
    }

    @Test fun `CL-08a a turn saved after a local turn answers a call it does not follow`() {
        // The 400 seen on a phone: a retried turn kept results for a call two messages back.
        val broken = listOf(
            user(text("Invented millet bowl")),
            assistant(call("toolu_a")),
            user(result("toolu_a"), text("Add today's planned lunch")),
            assistant(text("Added the planned lunch."), call("toolu_local")),
            user(result("toolu_a"), text("Dinner photo")),
        )
        val problems = ToolPairing.problems(broken)
        assertTrue(problems.any { it.startsWith("messages.4.content.0: tool_result toolu_a has no tool_use") })
        assertTrue(problems.any { it.startsWith("messages.3: tool_use toolu_local has no tool_result") })

        val repaired = ToolPairing.repair(broken)
        assertEquals(emptyList<String>(), ToolPairing.problems(repaired))
        assertEquals(broken.take(4), repaired.take(4))
        assertEquals(
            user("""{"type":"tool_result","tool_use_id":"toolu_local","content":"${ToolPairing.NO_RESULT}","is_error":true}""",
                text("Dinner photo")),
            repaired[4],
        )
    }

    @Test fun `CL-08a repeated results and results after text are named and fixed`() {
        val broken = listOf(
            user(text("Invented millet bowl")),
            assistant(call("toolu_a"), call("toolu_b")),
            user(result("toolu_a"), text("more"), result("toolu_b"), result("toolu_a")),
        )
        val problems = ToolPairing.problems(broken)
        assertTrue(problems.any { it.contains("toolu_b comes after other content") })
        assertTrue(problems.any { it.contains("toolu_a is repeated") })

        val repaired = ToolPairing.repair(broken)
        assertEquals(emptyList<String>(), ToolPairing.problems(repaired))
        assertEquals(user(result("toolu_a"), result("toolu_b"), text("more")), repaired[2])
    }

    @Test fun `CL-08a an open call before another assistant message gets an error result`() {
        val broken = listOf(
            user(text("Invented millet bowl")),
            assistant(call("toolu_a")),
            assistant(text("Anything else?")),
            user(text("No")),
        )
        assertTrue(ToolPairing.problems(broken).any { it.contains("toolu_a has no tool_result") })
        val repaired = ToolPairing.repair(broken)
        assertEquals(emptyList<String>(), ToolPairing.problems(repaired))
        assertEquals(5, repaired.size)
    }

    @Test fun `CL-08a a message left with only an orphan result keeps a text block`() {
        val broken = listOf(
            user(text("Invented millet bowl")),
            assistant(text("Noted.")),
            user(result("toolu_gone")),
        )
        val repaired = ToolPairing.repair(broken)
        assertEquals(emptyList<String>(), ToolPairing.problems(repaired))
        assertEquals(user(text(ToolPairing.OMITTED)), repaired[2])
    }

    @Test fun `CL-08a a final assistant message with an open call is allowed`() {
        val open = listOf(user(text("Invented millet bowl")), assistant(call("toolu_a")))
        assertEquals(emptyList<String>(), ToolPairing.problems(open))
    }

    @Test fun `CL-08a problem text names positions and ids only`() {
        val broken = listOf(
            user(text("Invented secret meal")),
            assistant(text("x")),
            user(result("toolu_gone"), text("Invented secret meal")),
        )
        ToolPairing.problems(broken).forEach { assertTrue(!it.contains("secret")) }
    }
}
