package com.piyushdoorwar.ahaarly.cost

import android.app.Application
import com.piyushdoorwar.ahaarly.claude.JsonObjectMessage
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.core.chat.ReplyLimit
import com.piyushdoorwar.ahaarly.core.chat.ReplyPatience
import com.piyushdoorwar.ahaarly.core.model.MyFood
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

/** CL-04a and PK-06a through the app's own day chat, answered on this machine. Invented foods. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CutOffReplyTest {
    private val context = RuntimeEnvironment.getApplication()
    private val sent = mutableListOf<JsonObject>()
    private val cutOff = { body: JsonObject -> CostFixtures.textReply(body.string("model")!!, "Zorble text", stop = "max_tokens") }
    private val good = { body: JsonObject -> CostFixtures.textReply(body.string("model")!!, "Invented reply.") }
    private fun proposal(input: String) = { body: JsonObject -> CostFixtures.toolReply(body.string("model")!!, "propose_food_entries", input) }
    private fun JsonObject.limit() = getValue("max_tokens").jsonPrimitive.int

    private fun world(vararg answers: (JsonObject) -> String, block: suspend World.() -> Unit) = runBlocking {
        CostMeter(null, PriceTable(10.0, emptyMap()), canned = { body -> sent += body; answers[minOf(sent.size, answers.size) - 1](body) }).use { meter ->
            World(context, meter, heavy = false).use { it.block() }
        }
    }
    private fun photo() = Photos(File(context.cacheDir, "cut-photos"), null, null).meal()

    @Test fun `CL-04a a cut-off photo reply is dropped and the same request is sent once more`() = world(cutOff, good) {
        val shown = StringBuilder()
        val statuses = mutableListOf<String>()
        // As the chat screen does: every status starts the shown text again.
        assertNull(photoTurn("", photo(), onText = { shown.append(it) }, onStatus = { shown.clear(); statuses += it }))
        assertEquals(2, sent.size)
        assertEquals(sent[0], sent[1])
        assertEquals(listOf(8_000, 8_000), sent.map { it.limit() })
        assertEquals("Invented reply.", shown.toString())
        assertEquals(ReplyPatience.WORKING_TEXT, statuses.last())
        assertEquals(listOf("user", "assistant"), messages().map { it.role })
        assertFalse(messages().any { "Zorble" in it.api_content || "Zorble" in it.text.orEmpty() })
        // Both tries are logged as they were used, on the photo's own route.
        assertEquals(setOf("max_tokens" to "photo", "end_turn" to "photo"), usage().map { it.stop_reason to it.route }.toSet())
        assertEquals(2, usage().size)
    }

    @Test fun `CL-04a a second cut-off reply fails with Retry and never escalates`() = world(cutOff) {
        assertEquals(ReplyFailure.CUT_OFF, photoTurn("", photo()))
        assertEquals(listOf(HAIKU, HAIKU), sent.map { it.string("model") })
        assertTrue(ReplyFailure.canRetry(ReplyFailure.CUT_OFF))
        assertEquals(listOf(true), messages().map { it.awaiting_reply })
        assertFalse(messages().any { "Zorble" in it.api_content })
        assertEquals(2, usage().size)
    }

    @Test fun `CL-04a the second try is once a message and uses up no correction`() {
        val wrong = { count: Int -> proposal("""{"wrong":$count}""") }
        // One try dropped, then the same three rejected proposals as without it before the escalation (MR-05).
        world(cutOff, wrong(1), wrong(2), wrong(3), wrong(4), wrong(5)) { photoTurn("", photo()) }
        assertEquals(List(6) { HAIKU }, sent.map { it.string("model") })
        assertEquals(List(4) { "medium" } + List(2) { "high" }, sent.map { it.getValue("output_config").jsonObject.string("effort") })
        sent.clear()
        world(cutOff, wrong(1), cutOff) { assertEquals(ReplyFailure.CUT_OFF, photoTurn("", photo())) }
        assertEquals(3, sent.size)
    }

    @Test fun `CL-04a Stop between the two tries sends nothing more and keeps the message`() = world(cutOff, good) {
        var stopped = false
        try {
            photoTurn("", photo(), onStatus = { if (it == ReplyPatience.WORKING_TEXT) throw CancellationException("stop") })
        } catch (_: CancellationException) { stopped = true }
        assertTrue(stopped)
        assertEquals(1, sent.size)
        assertEquals(listOf(true), messages().map { it.awaiting_reply })
        assertEquals(listOf("max_tokens"), usage().map { it.stop_reason })
    }

    @Test fun `CL-04a a typed message keeps 16000 and is not tried again`() {
        world(cutOff, good) {
            assertThrows(ScenarioFailed::class.java) { runBlocking { turn("Two invented rotis") } }
        }
        assertEquals(listOf(16_000), sent.map { it.limit() })
    }

    @Test fun `CL-04a the My Foods request takes the same limits`() = world(good) {
        for (photos in listOf(true, false)) claude.foodReply("relay", ModelRouting.chat(photos),
            listOf(JsonObjectMessage("""{"role":"user","content":"An invented label"}""")), maxTokens = ReplyLimit.tokens(photos)) {}
        assertEquals(listOf(8_000, 16_000), sent.map { it.limit() })
        val limit = ReplyLimit()
        assertFalse(limit.tryAgain(false, "max_tokens"))
        assertFalse(limit.tryAgain(true, "refusal"))
        assertTrue(limit.tryAgain(true, "max_tokens"))
        assertFalse(limit.tryAgain(true, "max_tokens"))
    }

    private fun pack(kcal: Double, extra: String = "", saved: String? = null) = proposal("""{"items":[{"name":"Invented puffs","quantity":40,"unit":"g",
        "meal_type":"snack","kcal":$kcal,"protein_g":2.7,"carbs_g":24,"fat_g":6,"extra_nutrients":[$extra],"confidence":"high","basis":"label",
        ${saved?.let { "\"my_food_id\":\"$it\"," }.orEmpty()}
        "label":{"name":"Invented puffs","brand":"Grainby","pack_size":"80 g","basis":"g","per_100":[{"nutrient":"kcal","amount":402},
        {"nutrient":"protein_g","amount":7.3},{"nutrient":"sodium","amount":310},{"nutrient":"fiber_g","amount":3}]}}],"drinks":[]}""")

    @Test fun `PK-06a a slip and a missing nutrient take the label's own values in the entry and the saved food`() = world(pack(168.0)) {
        assertNull(photoTurn("I ate 40 g of this", photo()))
        assertEquals(1, sent.size)
        val values = proposal().first.single().amounts
        assertEquals(160.8, values.getValue("kcal"), 1e-9)
        assertEquals(2.92, values.getValue("protein_g"), 1e-9)
        assertEquals(24.0, values.getValue("carbs_g"), 1e-9)
        assertEquals(124.0, values.getValue("sodium"), 1e-9)
        assertEquals(1.2, values.getValue("fiber_g"), 1e-9)
        val save = dao.actionsForMessage(lastReply()!!.id).single { "Grainby" in it.payload }.payload
        // One 80 g pack, from the label itself.
        assertTrue(save, "\"kcal\":321.6" in save && "\"sodium\":248.0" in save)
    }

    @Test fun `PK-06a a saved food keeps its stored values and only gains what it lacks`() = world({ body -> pack(1.0, saved = ref)(body) }) {
        foods.save(MyFood(name = "Invented puffs", brand = "Grainby", size = "80 g", portion = 100.0, unit = "g",
            nutrients = mapOf("kcal" to 402.4, "protein_g" to 7.3, "carbs_g" to 60.0, "fat_g" to 15.0)))
        ref = foods.usable().single().id
        assertNull(photoTurn("I ate 40 g of this", photo()))
        val values = proposal().first.single().amounts
        assertEquals(160.96, values.getValue("kcal"), 1e-9)
        assertEquals(124.0, values.getValue("sodium"), 1e-9)
        assertEquals(1.2, values.getValue("fiber_g"), 1e-9)
    }
    private var ref = ""

    @Test fun `PK-06a a wrong amount is still sent back to Claude`() = world(pack(402.0), pack(161.0)) {
        assertNull(photoTurn("I ate 40 g of this", photo()))
        assertEquals(2, sent.size)
        assertTrue("does not scale to the proposed eaten value" in sent[1].toString())
        assertEquals(160.8, proposal().first.single().amounts.getValue("kcal"), 1e-9)
    }
}
