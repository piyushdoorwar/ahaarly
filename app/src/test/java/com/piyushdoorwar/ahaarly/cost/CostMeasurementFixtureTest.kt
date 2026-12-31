package com.piyushdoorwar.ahaarly.cost

import android.app.Application
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.math.BigDecimal
import java.net.InetSocketAddress
import java.time.LocalDate
import java.util.Collections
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

/**
 * Spec 46 acceptance on invented numbers. A loopback server stands in for the provider and the
 * credits summary; nothing leaves this machine and nothing here is a measurement.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class CostMeasurementFixtureTest {
    private val today = LocalDate.parse("2026-12-22")
    private val haiku = Prices(0.10, 0.125, 0.20, 0.01, 0.50)
    private val haikuLong = Prices(0.50, 0.625, 1.00, 0.05, 2.50)
    private val sonnet = Prices(2.00, 2.50, 4.00, 0.10, 10.00)
    private val table = PriceTable(10.0, mapOf(HAIKU to haiku, HAIKU_LONG to haikuLong, SONNET to sonnet))
    private val input = CostInput(today.toString(), table, RateCardInput(1, 100, 10.0, table.models), fxInrPerUsd = 92.37)
    private lateinit var server: HttpServer
    private lateinit var out: File
    private val charged = Collections.synchronizedList(mutableListOf<Pair<String, Long>>())
    private val requests = Collections.synchronizedList(mutableListOf<JsonObject>())
    private val markers = mutableSetOf<String>()
    /** Lets a test overcharge. */
    private var chargeFactor = 1.0

    @Before fun open() {
        out = createTempDirectory("cost-fixture").toFile()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange -> exchange.use {
            val path = exchange.requestURI.path
            val data = if (path == "/api/credits") summary() else {
                val body = Json.parseToJsonElement(exchange.requestBody.readBytes().decodeToString()).jsonObject
                requests += body
                if (path.endsWith("count_tokens")) """{"input_tokens":${body.toString().length / 4}}"""
                else provider(body, exchange.requestHeaders.getFirst("Ahaarly-Request-Id"))
            }
            val bytes = data.encodeToByteArray()
            exchange.responseHeaders.add("Content-Type", if (data.startsWith("{")) "application/json" else "text/event-stream")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.write(bytes)
        } }
        server.start()
    }

    @After fun close() { server.stop(0); out.deleteRecursively() }

    private fun base() = "http://127.0.0.1:${server.address.port}"

    private fun summary() = buildJsonObject {
        put("rateCardVersion", 1)
        putJsonArray("activeModels") { add(HAIKU); add(SONNET) }
        put("balanceMicro", 1_000_000_000L)
        putJsonObject("today") { put("remainingCapMicro", 1_000_000_000L) }
        putJsonArray("recentRequests") {
            charged.toList().takeLast(50).forEach { (id, micro) -> addJsonObject { put("requestId", id); put("chargedMicro", micro) } }
        }
    }.toString()

    /** Answers like a model that does what each scenario asks, with a cache that obeys the markers. */
    private fun provider(body: JsonObject, requestId: String?): String {
        val model = body.getValue("model").jsonPrimitive.content
        val system = body["system"] as? JsonArray
        val messages = body.getValue("messages").jsonArray
        val last = messages.last().jsonObject.getValue("content").toString()
        val tools = (body["tools"] as? JsonArray)?.map { it.jsonObject.string("name") }.orEmpty()
        val first = system?.firstOrNull()?.jsonObject?.string("text").orEmpty()
        val cold = first.startsWith("Measurement marker")
        val shared = system?.getOrNull(1)?.jsonObject?.string("text").orEmpty().startsWith("Measurement marker")
        val followUp = messages.size > 1
        // A marker seen before means the per-user part is cached by now.
        val marker = (system.orEmpty()).map { it.jsonObject.string("text").orEmpty() }
            .firstOrNull { it.startsWith("Measurement marker") }?.substringBefore("\n")
        val seen = marker != null && !markers.add(marker)
        val read = when {
            system == null -> 0L
            seen -> 6_000L
            cold -> 0L
            shared -> 5_000L
            else -> 6_000L
        }
        val search = "web_search" in tools
        val tokens = CostFixtures.usage(input = 1_000, write = if (system != null) 500 else 0, read = read, output = 200,
            searches = if (search) 3 else 0)
        charged += requireNotNull(requestId ?: "none") to
            (CostMath.usd(model, tokens, table).movePointRight(8).toLong() * chargeFactor).toLong()
        val meal = """{"items":[{"name":"Invented bowl","brand":"","quantity":1,"unit":"bowl","meal_type":"lunch","kcal":300,"protein_g":10,"carbs_g":40,"fat_g":8,"extra_nutrients":[],"confidence":"high","basis":"knowledge","catalog_barcode":"","source_url":""}],"drinks":[]}"""
        return when {
            "Check my food log" in last && "tool_result\",\"tool_use_id\":\"toolu_invented_1\"" !in last ->
                CostFixtures.toolReply(model, "get_food_log", """{"start_date":"$today","end_date":"$today"}""", tokens)
            "Check my food log" in last -> CostFixtures.textReply(model, tokens = tokens)
            "propose_food_entries" in tools && (!followUp || "Food day" in last || "rejected" in last) ->
                CostFixtures.toolReply(model, "propose_food_entries", meal, tokens)
            else -> CostFixtures.textReply(model, tokens = tokens)
        }
    }

    private fun run(
        input: CostInput = this.input, proxy: Boolean = true, key: Boolean = true, only: List<Scenario> = scenarios,
        cap: String = "3", reps: Int = 3,
    ): Report {
        val context = RuntimeEnvironment.getApplication()
        return CostRun(CostConfig(context, input,
            proxy = if (proxy) Upstream("${base()}/api/ai", "Authorization" to "Bearer invented", true, "${base()}/api/credits") else null,
            direct = if (key) Upstream.direct("invented", base()) else null,
            out = out, photos = Photos(File(context.cacheDir, "fixture-photos"), null, null),
            reps = reps, capUsd = BigDecimal(cap), only = only, log = {},
        )).execute(today)
    }

    @Test fun `CM-01 a plain unit test run has no opt-in and makes no network call`() {
        assertNull(CostOptions.from { null })
        assertNull(CostOptions.from { name -> "present".takeIf { name != CostOptions.OPT_IN } })
        assertNull(CostOptions.from { name -> "0".takeIf { name == CostOptions.OPT_IN } })
        // The paid test itself reads the real environment; in a plain run it has no opt-in either.
        if (System.getenv(CostOptions.OPT_IN) != "1") assertNull(CostOptions.from(System::getenv))
        assertTrue(requests.isEmpty())
    }

    @Test fun `CM-07 every scenario runs through the app's request code against a fixture provider`() {
        val report = run()
        assertEquals(report.incomplete.toString(), emptyList<String>(), report.incomplete)
        assertEquals(report.failures.toString(), emptyList<String>(), report.failures)
        assertEquals("pass", report.verdict)
        assertEquals(scenarios.map { it.id }.toSet(), report.figures.map { it.scenario }.toSet())
        assertTrue(report.figures.all { it.runs >= 3 })
        assertEquals(setOf("quick entry", "label read by rules", "barcode in My Foods", "barcode in the catalog"),
            report.zeroCreditActions.keys)
        assertEquals(28, report.blocks.size)
        // MR-05, MR-13: the forced rejections take S5 to its second try, which is on the fast model too.
        assertTrue(report.figures.any { it.scenario == "S5" })
        assertTrue(File(out, "runs.jsonl").readLines().filter { "\"S5\"" in it }.all { "\"$HAIKU\"" in it })
        assertTrue(File(out, "runs.jsonl").readLines().none { SONNET in it })
    }

    @Test fun `CM-04 a fixture run's output holds only counts`() {
        run(only = scenarios.filter { it.id in setOf("S2", "S4") }, reps = 1)
        val lines = File(out, "runs.jsonl").readLines()
        assertTrue(lines.isNotEmpty())
        val fields = setOf("scenario", "model", "state", "input", "cacheWrite5m", "cacheWrite1h", "cacheRead", "output",
            "searches", "usd", "chargedMicro", "stopReason", "elapsedMs")
        lines.forEach { assertEquals(fields, Json.parseToJsonElement(it).jsonObject.keys) }
        val written = out.walk().filter { it.isFile }.joinToString("\n") { it.readText() }
        listOf("invented\"", "Bearer", "rotis", "Invented bowl", "Vegetarian", "vegetarian", "base64", "toolu_").forEach {
            assertFalse(it, it in written)
        }
    }

    @Test fun `CM-09 the run fails and spends nothing when the day's prices differ from the rate card`() {
        val changed = input.copy(officialPrices = table.copy(models = table.models + (SONNET to sonnet.copy(output = 12.0))))
        val report = run(changed)
        assertEquals("fail", report.verdict)
        assertTrue(requests.isEmpty())
        assertTrue(CostMath.inputProblems(input.copy(checkedOn = "2026-12-21"), today).isNotEmpty())
        assertTrue(CostMath.inputProblems(input.copy(officialPrices = table.copy(webSearchPer1000 = 12.0)), today).isNotEmpty())
        assertTrue(CostMath.inputProblems(input, today).isEmpty())
    }

    @Test fun `CM-10 worked example`() {
        val tokens = TokenCounts(input = 2_000, cacheRead = 15_000, output = 1_500)
        assertEquals(0, BigDecimal("0.00110").compareTo(CostMath.usd(HAIKU, tokens, table)))
        // Over 100,000 prompt tokens every token takes the long price; searches are USD 0.01 each.
        val long = TokenCounts(input = 1_000, cacheRead = 100_000, output = 1_000, searches = 2)
        assertEquals(0, BigDecimal("0.028").compareTo(CostMath.usd(HAIKU, long, table)))
        assertEquals(1.0 * 92.37 * 1.03 * 1.18, CostMath.rupees(1.0, input, registered = false), 1e-9)
        assertEquals(92.37 * 1.03, CostMath.rupees(1.0, input, registered = true), 1e-9)
    }

    @Test fun `CM-11 the spec's table`() {
        val expected = listOf(listOf(60.4, 59.1, 52.2), listOf(47.2, 45.4, 36.3), listOf(34.0, 31.8, 20.4))
        CostMath.packs.zip(expected).forEach { (pack, row) ->
            assertEquals(row[0], CostMath.margin(pack, input, false) * 100, 0.05)
            assertEquals(row[1], CostMath.margin(pack, input, true) * 100, 0.05)
            assertEquals(row[2], CostMath.margin(pack, input, true, 0.25) * 100, 0.05)
        }
    }

    @Test fun `CM-12 every pack needs 30 percent in both tax cases, and a low 25 percent fee margin warns`() {
        assertTrue(CostMath.marginPasses(input))
        assertTrue(CostMath.highFeeWarnings(input).isEmpty())
        assertFalse(CostMath.marginPasses(input.copy(fxInrPerUsd = 96.0)))
        assertTrue(CostMath.highFeeWarnings(input.copy(fxInrPerUsd = 100.0)).isNotEmpty())
    }

    @Test fun `CM-13 charged credits are between 100 and 110 percent of provider cost`() {
        val usd = BigDecimal("0.0011")
        assertFalse(CostMath.faithful(109_999, usd))
        assertTrue(CostMath.faithful(110_000, usd))
        assertTrue(CostMath.faithful(121_000, usd))
        assertFalse(CostMath.faithful(121_001, usd))
        chargeFactor = 1.2
        val report = run(only = scenarios.filter { it.id == "S1" }, reps = 1)
        assertEquals("fail", report.verdict)
        assertTrue(report.failures.toString(), report.failures.any { "S1" in it })
    }

    @Test fun `CM-02 CM-08 one credential or a reached spend cap is incomplete, never a pass`() {
        val only = scenarios.filter { it.id == "S1" }
        assertEquals("incomplete", run(proxy = false, only = only, reps = 1).verdict)
        assertEquals("incomplete", run(key = false, only = only, reps = 1).verdict)
        requests.clear()
        val capped = run(cap = "0.000001", only = only)
        assertEquals("incomplete", capped.verdict)
        assertTrue(capped.incomplete.any { "spend_cap" in it })
        // Token counting is free; only one request that is billed got through.
        assertEquals(1, requests.count { "max_tokens" in it })
    }

    @Test fun `CM-06 the cache state is confirmed from the usage fields`() {
        val none = TokenCounts()
        val written = TokenCounts(input = 10, cacheWrite5m = 900, cacheRead = 0)
        val shared = TokenCounts(input = 10, cacheWrite5m = 400, cacheRead = 500)
        val warm = TokenCounts(input = 10, cacheRead = 900)
        assertTrue(CostMath.cacheMatches(CacheState.COLD, written, null))
        assertFalse(CostMath.cacheMatches(CacheState.COLD, shared, null))
        assertTrue(CostMath.cacheMatches(CacheState.SHARED_WARM, shared, null))
        assertFalse(CostMath.cacheMatches(CacheState.SHARED_WARM, written, null))
        assertFalse(CostMath.cacheMatches(CacheState.SHARED_WARM, none, null))
        assertTrue(CostMath.cacheMatches(CacheState.WARM, warm, shared))
        assertFalse(CostMath.cacheMatches(CacheState.WARM, shared, shared))
    }

    @Test fun `CM-14 value is flagged for acceptance, not failed`() {
        val medians = mapOf(("S2" to CacheState.COLD) to 1.0, ("S2" to CacheState.WARM) to 1.0,
            ("S3" to CacheState.WARM) to 1.0, ("S4" to CacheState.COLD) to 15.0)
        val values = packValues(medians).associateBy { it.pack }
        assertEquals(2, values.getValue("credits_trial_30").buys["S4 cold"])
        assertEquals(1, values.getValue("credits_trial_30").needsAcceptance.size)
        assertEquals(500.0 / 19, values.getValue("credits_500").daysForReferenceDay!!, 1e-9)
        assertEquals(1, values.getValue("credits_500").needsAcceptance.size)
        assertTrue(values.getValue("credits_200").needsAcceptance.isEmpty())
    }
}
