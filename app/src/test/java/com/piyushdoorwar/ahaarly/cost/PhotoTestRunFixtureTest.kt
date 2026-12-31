package com.piyushdoorwar.ahaarly.cost

import android.app.Application
import com.sun.net.httpserver.HttpServer
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigDecimal
import java.net.InetSocketAddress
import java.time.LocalDate
import java.util.Base64
import java.util.Collections
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

/** MR-11 through the app's request code against a provider on this machine. Invented photos and answers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoTestRunFixtureTest {
    private lateinit var server: HttpServer
    private lateinit var folder: File
    private lateinit var out: File
    private val requests = Collections.synchronizedList(mutableListOf<JsonObject>())
    private val log = mutableListOf<String>()
    /** (model, how many requests so far) to an HTTP status and body. */
    private var provider: (JsonObject, Int) -> Pair<Int, String> = { body, _ -> 200 to meal(body) }

    @Before fun open() {
        folder = createTempDirectory("photo-fixture").toFile()
        out = File(folder, "results/one")
        ImageIO.write(BufferedImage(3000, 2000, BufferedImage.TYPE_INT_RGB).apply {
            createGraphics().run { color = Color(200, 150, 90); fillOval(400, 300, 2000, 1500); dispose() }
        }, "jpg", File(folder, "secretplate.jpg"))
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange -> exchange.use {
            val body = Json.parseToJsonElement(exchange.requestBody.readBytes().decodeToString()).jsonObject
            requests += body
            val (status, data) = provider(body, requests.size)
            exchange.responseHeaders.add("Content-Type", if (status == 200) "text/event-stream" else "application/json")
            exchange.sendResponseHeaders(status, data.length.toLong())
            exchange.responseBody.write(data.encodeToByteArray())
        } }
        server.start()
    }

    @After fun close() { server.stop(0); folder.deleteRecursively() }

    private fun meal(body: JsonObject, kcal: Int = 480) = CostFixtures.toolReply(body.string("model")!!, "propose_food_entries",
        """{"items":[{"name":"Glim roti","brand":"","quantity":1,"unit":"plate","meal_type":"lunch","kcal":$kcal,"protein_g":10,"carbs_g":40,"fat_g":8,"extra_nutrients":[],"confidence":"high","basis":"knowledge","catalog_barcode":"","source_url":""}],"drinks":[]}""",
        CostFixtures.usage(input = 1_000, write = 5_000, output = 500))
    private fun rejected(body: JsonObject, count: Int) =
        CostFixtures.toolReply(body.string("model")!!, "propose_food_entries", """{"wrong":$count}""")

    private val photo = TestPhoto("p1", "secretplate.jpg", "meal", "inventedset", "estimate", "Secret Dhaba menu", false,
        listOf(listOf("glim roti", "hidden synonym"), listOf("zorb dal")), kcal = 400.0, message = "My invented lunch")

    private fun run(cap: String = "4", runs: Int = 1, models: List<String> = PhotoScore.BOTH, vararg photos: TestPhoto = arrayOf(photo)): PhotoReport =
        PhotoTestRun(PhotoTestConfig(RuntimeEnvironment.getApplication(), folder, PhotoManifest(1, photos = photos.toList()),
            Upstream.direct("inventedkey", "http://127.0.0.1:${server.address.port}"), out, runs, BigDecimal(cap), log = { log += it }, models = models))
            .execute(LocalDate.parse("2026-12-31"))

    private fun rows() = File(out, "answers.jsonl").readLines().map { Json.parseToJsonElement(it).jsonObject }

    @Test fun `MR-11 a plain unit test run has no opt-in and makes no network call`() {
        assertNull(PhotoTestOptions.from { null })
        assertNull(PhotoTestOptions.from { name -> "1".takeIf { name == PhotoTestOptions.OPT_IN } })
        assertNull(PhotoTestOptions.from { name -> "present".takeIf { name != PhotoTestOptions.OPT_IN } })
        if (System.getenv(PhotoTestOptions.OPT_IN) == null) assertNull(PhotoTestOptions.from(System::getenv))
        assertTrue(requests.isEmpty())
    }

    @Test fun `MR-11 both models get the same photo message, sized by the app, without its name or true value`() {
        val report = run(runs = 2)
        assertEquals(listOf(HAIKU, SONNET, HAIKU, SONNET), requests.map { it.string("model") })
        assertEquals(1, requests.map { it.getValue("tools") }.distinct().size)
        assertEquals(1, requests.map { it.getValue("system") }.distinct().size)
        assertEquals(setOf("medium"), requests.map { it.getValue("output_config").jsonObject.string("effort") }.toSet())
        val images = requests.map { body -> Regex("\"data\":\"([^\"]+)\"").findAll(body.toString()).single().groupValues[1] }
        assertEquals(1, images.distinct().size)
        val jpeg = Base64.getDecoder().decode(images.first())
        val size = ImageIO.read(ByteArrayInputStream(jpeg))
        assertEquals(1568 to 1045, size.width to size.height)
        assertFalse("Exif" in jpeg.toString(Charsets.ISO_8859_1))
        requests.forEach { body ->
            assertEquals(1, body.getValue("messages").jsonArray.size)
            assertTrue("My invented lunch" in body.toString())
            listOf("secretplate", "Secret Dhaba", "hidden synonym", "zorb", "inventedset", "estimate\"", "inventedkey")
                .forEach { assertFalse(it, it in body.toString()) }
        }
        assertEquals(listOf(PhotoScore.EARLY_SIGNAL), report.verdicts.map { it.verdict })
        assertEquals(0.2, report.groups.first().medianKcalError, 1e-9)
    }

    @Test fun `MR-11 CM-04 the output holds only ids, scores, token counts, cost and time`() {
        run()
        val fields = setOf("photo", "group", "source", "counts", "model", "run", "mainFoods", "found", "invented", "proposed",
            "failed", "first", "ended", "replies", "kcalError", "inRange", "knownErrors", "printedValues", "printedRight", "requests", "input", "cacheWrite",
            "cacheRead", "output", "usd", "elapsedMs", "chargedMicro")
        rows().forEach { assertEquals(fields, it.keys) }
        val written = out.walk().filter { it.isFile }.joinToString("\n") { it.readText() } + log.joinToString("\n")
        listOf("inventedkey", "x-api-key", "secretplate", "roti", "dal", "lunch", "Secret", "base64", "toolu_", "400.0")
            .forEach { assertFalse(it, it in written) }
        assertEquals(setOf("answers.jsonl", "report.json"), out.list()!!.toSet())
    }

    @Test fun `MR-11 fast only asks just the fast model, scores it and is never a pass`() {
        val report = run(runs = 2, models = listOf(HAIKU))
        assertEquals(setOf(HAIKU), requests.map { it.string("model") }.toSet())
        assertEquals(2, rows().size)
        assertEquals(setOf(HAIKU), report.groups.map { it.model }.toSet())
        assertEquals(0.2, report.groups.first().medianKcalError, 1e-9)
        assertEquals(listOf(PhotoScore.EARLY_SIGNAL), report.verdicts.map { it.verdict })
        assertTrue(report.verdicts.single().reasons.any { "only the fast model" in it })
    }

    @Test fun `MR-11 an answer still rejected after the corrections has failed on either model`() {
        provider = { body, count -> 200 to rejected(body, count) }
        run()
        val (fast, deep) = rows()
        assertTrue(fast.getValue("failed").jsonPrimitive.boolean)
        assertTrue(deep.getValue("failed").jsonPrimitive.boolean)
        // MR-13: fast has had its second try as well; the deep model never helps it.
        assertEquals("5", fast.getValue("requests").jsonPrimitive.content)
        assertEquals(5, requests.count { it.string("model") == HAIKU })
        assertEquals(requests.size - 5, deep.getValue("requests").jsonPrimitive.int)
    }

    @Test fun `MR-11 MR-13 an answer that the second fast try gets right has not failed`() {
        provider = { body, count -> 200 to if (count <= 3) rejected(body, count) else meal(body) }
        run(models = listOf(HAIKU))
        assertEquals("card", rows().single().string("ended"))
        assertFalse(rows().single().getValue("failed").jsonPrimitive.boolean)
        assertEquals("high", requests.last().getValue("output_config").jsonObject.string("effort"))
        assertEquals(4, requests.size)
    }

    @Test fun `MR-11 a corrected answer has not failed`() {
        provider = { body, count -> 200 to if (count == 1) rejected(body, count) else meal(body) }
        run()
        val fast = rows().first()
        assertFalse(fast.getValue("failed").jsonPrimitive.boolean)
        assertEquals("2", fast.getValue("requests").jsonPrimitive.content)
        assertEquals("1", fast.getValue("found").jsonPrimitive.content)
    }

    @Test fun `MR-11 each answer records how it ended as one fixed word and the report counts them`() {
        val answers = listOf<(JsonObject) -> String>(
            { meal(it) },
            { CostFixtures.toolReply(HAIKU, "ask_choice", """{"question":"Glim?","multi":false,"options":[{"label":"A","value":"a"},{"label":"B","value":"b"}]}""") },
            { CostFixtures.textReply(HAIKU) },
            // CL-04a: the app's own second try is part of the answer.
            { CostFixtures.textReply(HAIKU, stop = "max_tokens") }, { CostFixtures.textReply(HAIKU, stop = "max_tokens") },
            { CostFixtures.textReply(HAIKU, stop = "refusal") })
        provider = { body, count -> 200 to answers[count - 1](body) }
        val files = (1..5).map { photo.copy(id = "p$it", file = "p$it.jpg").also { p ->
            File(folder, "secretplate.jpg").copyTo(File(folder, p.file)) } }
        val report = run(models = listOf(HAIKU), photos = files.toTypedArray())
        assertEquals(listOf("card", "question", "text", "cut_off", "other"), rows().map { it.string("ended") })
        assertEquals(listOf(1, 1, 1, 2, 1), rows().map { it.getValue("requests").jsonPrimitive.int })
        assertEquals(mapOf(Ended.card to 1, Ended.question to 1, Ended.text to 1, Ended.cut_off to 1, Ended.other to 1),
            report.groups.first().ended)
        assertTrue(log.any { "ended=card:1,question:1,text:1,cut_off:1,other:1" in it })
        requests.clear()
        provider = { body, count -> 200 to rejected(body, count) }
        assertEquals(mapOf(Ended.rejected to 1), run(models = listOf(HAIKU)).groups.first().ended)
    }

    @Test fun `MR-11 CL-04a the reserve follows the request's own limit`() {
        fun body(max: Int) = buildJsonObject { put("model", HAIKU); put("max_tokens", max) }
        assertEquals(0.004, PhotoTestRun.reserve(body(16_000)).subtract(PhotoTestRun.reserve(body(8_000))).toDouble(), 1e-6)
        run(models = listOf(HAIKU))
        assertEquals(8_000, requests.single().getValue("max_tokens").jsonPrimitive.int)
    }

    @Test fun `MR-11 the cap stops the run before a request that could pass it`() {
        // Above one fast request's reserve, below a deep one's 8,000 output tokens at USD 10 a million.
        val report = run(cap = "0.10")
        assertEquals("spend_cap", report.stopped)
        assertEquals(listOf(HAIKU), requests.map { it.string("model") })
        assertTrue(report.spentUsd <= 0.10)
        assertEquals(PhotoScore.INCOMPLETE, report.verdicts.single().verdict)
    }

    @Test fun `MR-11 a dropped request is tried once more and is never scored as a wrong answer`() {
        provider = { body, count -> if (count == 1) 529 to """{"type":"error"}""" else 200 to meal(body) }
        assertEquals(PhotoScore.EARLY_SIGNAL, run().verdicts.single().verdict)
        requests.clear()
        provider = { body, _ -> if (body.string("model") == SONNET) 529 to """{"type":"error"}""" else 200 to meal(body) }
        val report = run()
        assertEquals(3, requests.size)
        assertEquals(PhotoScore.INCOMPLETE, report.verdicts.single().verdict)
        requests.clear()
        provider = { _, _ -> 401 to """{"type":"error"}""" }
        assertEquals("request_refused", run().stopped)
        assertEquals(1, requests.size)
    }

    @Test fun `MR-11 a dry run counts and estimates without any request and writes nothing`() {
        val estimate = PhotoTestRun(PhotoTestConfig(RuntimeEnvironment.getApplication(), folder, PhotoManifest(1, photos = listOf(photo)),
            upstream = null, out = null, log = { log += it })).dryRun()
        assertEquals(4, estimate.answers)
        assertTrue(estimate.typicalUsd > 0 && estimate.highUsd > estimate.typicalUsd)
        assertTrue(requests.isEmpty())
        assertFalse(out.exists())
        assertFalse(log.joinToString("\n").contains("secretplate"))
    }
}
