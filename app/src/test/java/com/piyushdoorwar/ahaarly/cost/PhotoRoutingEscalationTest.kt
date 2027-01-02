package com.piyushdoorwar.ahaarly.cost

import android.app.Application
import com.piyushdoorwar.ahaarly.core.barcode.LabelRules
import com.piyushdoorwar.ahaarly.core.chat.PhotoRouting
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** MR-12 through the app's own day chat, answered on this machine: no network call, invented data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PhotoRoutingEscalationTest {
    private val context = RuntimeEnvironment.getApplication()
    private val table = PriceTable(10.0, emptyMap())
    private fun read(text: String) = PhotoLabelRead(emptySet(), text, LabelRules.read(text))
    private fun JsonObject.model() = string("model")
    private fun JsonObject.images() = Regex("\"type\":\"image\"").findAll(getValue("messages").toString()).count()

    private fun JsonObject.effort() = getValue("output_config").jsonObject.string("effort")
    /** MR-13: three first tries, then one second try with its last correction. */
    private val second = List(3) { HAIKU to "medium" } + List(2) { HAIKU to "high" }

    /** Sends one photo message; every answer is [answer]. Returns the requests and the logged reasons. */
    private fun send(
        routing: PhotoRouting, text: String, answer: (JsonObject, Int) -> String,
    ): Pair<List<JsonObject>, List<String>> = runBlocking {
        val sent = mutableListOf<JsonObject>()
        CostMeter(null, table, canned = { body -> sent += body; answer(body, sent.size) }).use { meter ->
            World(context, meter, heavy = false, photoRouting = routing).use { world ->
                val photo = Photos(File(context.cacheDir, "routing-photos"), null, null).meal()
                try { world.turn("My invented lunch", photo, read(text)) } catch (_: ScenarioFailed) { }
                sent.filter { "tools" in it } to world.usageReasons()
            }
        }
    }

    /** A different unusable proposal each time, so that every correction round is used. */
    private val rejected = { body: JsonObject, count: Int ->
        CostFixtures.toolReply(body.model()!!, "propose_food_entries", """{"wrong":$count}""")
    }

    @Test fun `MR-12 a photo message on fast escalates once with its photo`() {
        val (requests, reasons) = send(PhotoRouting(mealOnFast = true, labelOnFast = false), "", rejected)
        assertEquals(second, requests.map { it.model() to it.effort() })
        assertTrue(requests.all { it.images() == 1 })
        assertEquals(listOf("photo", "photo", "photo", "escalation", "escalation"), reasons)
    }

    @Test fun `MR-13 a typed message gets one second try on fast at high effort`() = runBlocking {
        val sent = mutableListOf<JsonObject>()
        CostMeter(null, table, canned = { body -> sent += body; rejected(body, sent.size) }).use { meter ->
            World(context, meter, heavy = false).use { world ->
                try { world.turn("Two invented rotis") } catch (_: ScenarioFailed) { }
                assertEquals(second, sent.map { it.model() to it.effort() })
                assertEquals(listOf("text", "text", "text", "escalation", "escalation"), world.usageReasons())
            }
        }
    }

    @Test fun `MR-13 a label photo asked for on the second try does not start another`() {
        val ask = { body: JsonObject, count: Int ->
            if (count == 4) CostFixtures.toolReply(body.model()!!, "request_label_photo", """{"reason":"columns unclear"}""")
            else rejected(body, count)
        }
        val (requests, reasons) = send(PhotoRouting.SHIPPED, CostData.UNCLEAR_LABEL, ask)
        assertEquals(List(3) { "medium" } + List(3) { "high" }, requests.map { it.effort() })
        assertEquals(listOf(0, 0, 0, 0, 1, 1), requests.map { it.images() })
        assertEquals(List(3) { "text" } + List(3) { "escalation" }, reasons)
    }

    @Test fun `MR-12 the first model of a photo message in the day chat for each result`() {
        val done = { body: JsonObject, _: Int -> CostFixtures.textReply(body.model()!!) }
        fun first(meal: Boolean, label: Boolean, text: String) =
            send(PhotoRouting(meal, label), text, done).first.first().model()
        for (meal in listOf(false, true)) for (label in listOf(false, true)) {
            assertEquals(if (meal) HAIKU else SONNET, first(meal, label, ""))
            // A photo with text but no nutrition table cannot be told apart.
            assertEquals(if (meal && label) HAIKU else SONNET, first(meal, label, "Invented pack front"))
        }
    }

    @Test fun `MR-12 LR-08 a requested label photo follows the label result`() {
        val ask = { body: JsonObject, count: Int ->
            if (count == 1) CostFixtures.toolReply(body.model()!!, "request_label_photo", """{"reason":"columns unclear"}""")
            else CostFixtures.textReply(body.model()!!)
        }
        for (label in listOf(false, true)) {
            val (requests, reasons) = send(PhotoRouting(mealOnFast = false, labelOnFast = label), CostData.UNCLEAR_LABEL, ask)
            assertEquals(listOf(HAIKU, if (label) HAIKU else SONNET), requests.map { it.model() })
            assertEquals(listOf(0, 1), requests.map { it.images() })
            assertEquals(listOf("text", "photo"), reasons)
        }
    }

    @Test fun `LR-07a only the message with a text-only label offers the photo tool, without the weekly digest`() = runBlocking {
        fun JsonObject.tools() = getValue("tools").jsonArray.map { it.jsonObject.string("name") }
        val sent = mutableListOf<JsonObject>()
        CostMeter(null, table, canned = { body ->
            sent += body
            if (sent.count { "tools" in it } == 1 && "tools" in body)
                CostFixtures.toolReply(body.model()!!, "request_label_photo", """{"reason":"columns unclear"}""")
            else CostFixtures.textReply(body.model()!!)
        }).use { meter ->
            World(context, meter, heavy = false).use { world ->
                val label = Photos(File(context.cacheDir, "routing-photos"), null, null).label()
                world.turn("I ate 40 g of this", label, read(CostData.UNCLEAR_LABEL))
                world.turn("How was my week?")
            }
        }
        val (first, second, later) = sent.filter { "tools" in it }
        assertEquals(listOf(0, 1), listOf(first, second).map { it.images() })
        assertEquals(RequestPlan.labelLogToolNames, first.tools())
        assertEquals(first.getValue("tools"), second.getValue("tools"))
        assertEquals(RequestPlan.logToolNames, later.tools())
        // The earlier call stays in the stored chat.
        assertTrue("\"name\":\"request_label_photo\"" in later.getValue("messages").toString())
    }

    @Test fun `MR-10 the shipped day chat sends any photo to fast and escalates once`() {
        for (text in listOf("", "Invented pack front")) {
            val (requests, reasons) = send(PhotoRouting.SHIPPED, text, rejected)
            assertEquals(second, requests.map { it.model() to it.effort() })
            assertEquals(listOf("photo", "photo", "photo", "escalation", "escalation"), reasons)
        }
    }

    @Test fun `MR-12 with both constants off photos stay on deep and never escalate`() {
        val (requests, reasons) = send(PhotoRouting(mealOnFast = false, labelOnFast = false), "", rejected)
        assertTrue(requests.all { it.model() == SONNET })
        assertTrue(reasons.all { it == "photo" })
    }

    @Test fun `MR-12 CL-01 a photo message after a typed one repeats everything before its own turn`() = runBlocking {
        val sent = mutableListOf<JsonObject>()
        CostMeter(null, table, canned = { body -> sent += body; CostFixtures.textReply(body.model()!!) }).use { meter ->
            World(context, meter, heavy = true).use { world ->
                world.makeHeavy()
                world.turn("I had a bowl of invented dal")
                world.turn("My invented lunch", Photos(File(context.cacheDir, "routing-photos"), null, null).meal(), read(""))
            }
        }
        val (typed, photo) = sent.filter { "tools" in it }
        assertEquals(0 to 1, typed.images() to photo.images())
        // Model, tools, system, effort, cache settings: one cache for both kinds of message.
        // CL-04a: the reply limit differs and is not part of what is cached.
        assertEquals(JsonObject(typed - "messages" - "max_tokens"), JsonObject(photo - "messages" - "max_tokens"))
        // The history window slides by whole exchanges, so compare the turns that both requests hold.
        val before = typed.getValue("messages").jsonArray
        assertTrue(photo.getValue("messages").jsonArray.containsAll(before.takeLast(3)))
    }
}
