package com.piyushdoorwar.ahaarly.cost

import android.content.Context
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import com.piyushdoorwar.ahaarly.data.db.DayLabelRouting
import com.piyushdoorwar.ahaarly.data.db.MealPlanningContext
import com.piyushdoorwar.ahaarly.data.images.PhotoLabelRead
import com.piyushdoorwar.ahaarly.core.barcode.LabelRules
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import java.io.File
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

/** CM-04: the only fields a run writes. [state] ends in `_invalid` when the run did not match (CM-06). */
@Serializable
data class Row(
    val scenario: String, val model: String, val state: String, val input: Long, val cacheWrite5m: Long,
    val cacheWrite1h: Long, val cacheRead: Long, val output: Long, val searches: Long, val usd: Double?,
    val chargedMicro: Long?, val stopReason: String, val elapsedMs: Long,
)

@Serializable
data class BlockSize(val model: String, val block: String, val tokens: Long, val everyDayChatCall: Boolean)

@Serializable
data class Figure(
    val scenario: String, val state: String, val runs: Int, val medianUsd: Double, val highestUsd: Double,
    val medianRupeesUnregistered: Double, val medianRupeesRegistered: Double,
    val medianCredits: Double?, val highestCredits: Double?,
)

@Serializable
data class PackMargin(
    val pack: String, val unregistered: Double, val registered: Double,
    val unregisteredAtFee25: Double, val registeredAtFee25: Double,
)

@Serializable
data class Value(val pack: String, val buys: Map<String, Int>, val daysForReferenceDay: Double?, val needsAcceptance: List<String>)

/** Numbers, ids and fixed phrases only (CM-04). [verdict] is pass, fail or incomplete (CM-08). */
@Serializable
data class Report(
    val verdict: String, val checkedOn: String, val spentUsd: Double, val fxInrPerUsd: Double, val forexMarkup: Double,
    val playFee: Double, val gstRate: Double, val invoiceTaxUnregistered: Double, val rateCardVersion: Int,
    val officialPrices: PriceTable, val failures: List<String>, val incomplete: List<String>, val warnings: List<String>,
    val zeroCreditActions: Map<String, Int>, val figures: List<Figure>, val margins: List<PackMargin>,
    val value: List<Value>, val blocks: List<BlockSize>,
)

internal class CostConfig(
    val context: Context,
    val input: CostInput,
    /** The hosted proxy with a test account session: scenarios run here when present. */
    val proxy: Upstream?,
    /** The Anthropic API with the operator's key: token counting, and scenarios when there is no session. */
    val direct: Upstream?,
    val out: File,
    val photos: Photos,
    val reps: Int = 3,
    val capUsd: BigDecimal = BigDecimal("3"),
    val minIntervalMs: Long = 0,
    val only: List<Scenario> = scenarios,
    val log: (String) -> Unit = ::println,
)

internal class CostRun(private val config: CostConfig) {
    private val rows = mutableListOf<Row>()
    private val failures = linkedSetOf<String>()
    private val incomplete = linkedSetOf<String>()
    private val warnings = linkedSetOf<String>()
    private val zero = linkedMapOf<String, Int>()
    private val table = config.input.officialPrices

    fun execute(today: java.time.LocalDate = java.time.LocalDate.now()): Report = runBlocking {
        config.out.mkdirs()
        File(config.out, "runs.jsonl").delete()
        // CM-09: before anything is spent.
        failures += CostMath.inputProblems(config.input, today)
        if (failures.isNotEmpty()) {
            incomplete += "nothing was run: the report input is not usable"
            return@runBlocking report(BigDecimal.ZERO, emptyList())
        }
        if (config.proxy == null) incomplete += "no test account session: charged credits not measured"
        if (config.direct == null) incomplete += "no Anthropic key: block sizes not measured"
        val upstream = config.proxy ?: config.direct
        if (upstream == null) {
            incomplete += "nothing was run: no credential"
            return@runBlocking report(BigDecimal.ZERO, emptyList())
        }
        CostMeter(upstream, table, config.capUsd, config.minIntervalMs).use { meter ->
            if (upstream.hosted && !accountReady(meter)) return@use
            zeroCreditChecks(meter)
            for (scenario in config.only) {
                if (meter.stopped != null) break
                measure(meter, scenario)
            }
            meter.stopped?.let { incomplete += "run stopped: $it" }
        }
        val blocks = if (config.direct == null) emptyList() else try {
            blockSizes(config.direct)
        } catch (e: Exception) {
            incomplete += "block sizes could not be counted"
            emptyList()
        }
        report(spent, blocks)
    }

    private var spent = BigDecimal.ZERO

    private fun accountReady(meter: CostMeter): Boolean {
        val summary = meter.summary()
        val version = (summary?.get("rateCardVersion") as? JsonPrimitive)?.intOrNull
        val models = (summary?.get("activeModels") as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()
        if (version == null) incomplete += "the session or the credits summary was refused"
        else if (version != config.input.rateCard.version) failures += "the active rate card version differs from the input"
        else if (!models.containsAll(listOf(HAIKU, SONNET))) failures += "a shipped model is not on the active rate card"
        else {
            val needed = config.capUsd.toDouble() * 100 * 1_000_000
            val balance = (summary["balanceMicro"] as? JsonPrimitive)?.longOrNull ?: 0
            val today = ((summary["today"] as? JsonObject)?.get("remainingCapMicro") as? JsonPrimitive)?.longOrNull ?: 0
            if (balance < needed || today < needed)
                warnings += "test account balance or daily cap was below the spend cap in credits at the start"
            return true
        }
        return false
    }

    private suspend fun zeroCreditChecks(meter: CostMeter) {
        val checks: List<Pair<String, suspend World.() -> Unit>> = listOf(
            "quick entry" to { quickEntry() },
            "label read by rules" to { ruleLabel(config.photos.label()) },
            "barcode in My Foods" to { knownBarcode(inMyFoods = true) },
            "barcode in the catalog" to { knownBarcode(inMyFoods = false) },
        )
        for ((name, check) in checks) {
            val before = meter.requestCount
            try {
                World(config.context, meter, heavy = false).use { it.check() }
                if (meter.requestCount == before) zero[name] = 0 else failures += "$name made an AI request"
            } catch (e: Exception) {
                incomplete += "$name could not be checked"
            }
        }
    }

    private suspend fun measure(meter: CostMeter, scenario: Scenario) {
        val valid = mutableMapOf<CacheState, Int>()
        fun done(state: CacheState) = (valid[state] ?: 0) >= config.reps
        val groups = if (scenario.chat) listOf(listOf(CacheState.COLD), listOf(CacheState.SHARED_WARM, CacheState.WARM))
            else listOf(listOf(CacheState.AS_SENT))
        for (states in groups) {
            var attempts = 0
            // CM-06: an invalid run is repeated, up to as many times again as asked for.
            while (!states.all(::done) && attempts++ < config.reps * 2 && meter.stopped == null) {
                attempt(meter, scenario, states, valid)
            }
            states.filterNot(::done).forEach {
                incomplete += "${scenario.id} ${it.key}: ${valid[it] ?: 0} of ${config.reps} valid runs"
            }
        }
    }

    private suspend fun attempt(
        meter: CostMeter, scenario: Scenario, states: List<CacheState>, valid: MutableMap<CacheState, Int>,
    ) {
        World(config.context, meter, scenario.heavy).use { world ->
            var previous: TokenCounts? = null
            try {
                meter.marker = Marker.NONE
                meter.forceRejections = false
                scenario.prepare(world, config.photos)
                meter.begin()
                scenario.setup(world, config.photos)
                previous = meter.end().firstOrNull()?.tokens
                meter.markerText = UUID.randomUUID().toString()
                meter.marker = when (states.first()) {
                    CacheState.COLD -> Marker.INSTRUCTIONS
                    CacheState.SHARED_WARM -> Marker.PROFILE
                    else -> Marker.NONE
                }
                meter.forceRejections = scenario.forced
                for (state in states) {
                    meter.begin()
                    var happened = false
                    try {
                        if (state == CacheState.WARM) scenario.more(world, config.photos) else scenario.action(world, config.photos)
                        happened = true
                    } finally {
                        // Whatever was billed is written, even when the action then failed.
                        val calls = meter.end()
                        if (calls.isNotEmpty()) {
                            val ok = happened && scenario.happened(calls) &&
                                CostMath.cacheMatches(state, calls.first().tokens, previous)
                            previous = calls.first().tokens
                            record(meter, scenario.id, state, calls, ok)
                            if (ok) valid[state] = (valid[state] ?: 0) + 1
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Only a fixed category: exception messages can carry provider text (CL-15).
                config.log("CM ${scenario.id}: a run failed (${(e as? ScenarioFailed)?.reason ?: "request_or_app_error"})")
            } finally {
                meter.forceRejections = false
                meter.marker = Marker.NONE
                spent = meter.spent
            }
        }
    }

    private fun record(meter: CostMeter, id: String, state: CacheState, calls: List<Call>, valid: Boolean) {
        meter.charges(calls)
        val tokens = calls.fold(TokenCounts()) { sum, call -> sum + call.tokens }
        val usd = if (calls.any { it.usd == null }) null else calls.fold(BigDecimal.ZERO) { sum, call -> sum + call.usd!! }
        val charged = if (calls.any { it.chargedMicro == null }) null else calls.sumOf { it.chargedMicro!! }
        val known = listOf(HAIKU, SONNET)
        val row = Row(id, calls.map { it.servedModel }.distinct().joinToString("+") { if (it in known) it else "other" },
            if (valid) state.key else "${state.key}_invalid", tokens.input, tokens.cacheWrite5m, tokens.cacheWrite1h,
            tokens.cacheRead, tokens.output, tokens.searches, usd?.toDouble(), charged,
            calls.last().stopReason?.takeIf { it in STOP_REASONS } ?: "other", calls.sumOf { it.elapsedMs })
        rows += row
        File(config.out, "runs.jsonl").appendText(Json.encodeToString(row) + "\n")
        config.log("CM $id ${row.state}: usd=${row.usd} chargedMicro=${row.chargedMicro}")
        // CM-13: for every run through the proxy.
        if (usd != null && config.proxy != null) {
            if (charged == null) incomplete += "$id: a charge was not found in the credits summary"
            else if (!CostMath.faithful(charged, usd)) failures += "$id: charged credits outside 100% to 110% of provider cost"
        }
    }

    /** CM-05: by token counting, adding one block at a time, on both models. */
    private suspend fun blockSizes(direct: Upstream): List<BlockSize> {
        // The tools and system blocks exactly as the app sends them for a heavy user's typed meal.
        val body = CostMeter(null, table, canned = { CostFixtures.textReply(HAIKU) }).use { capture ->
            World(config.context, capture, heavy = true).use { world ->
                world.makeHeavy()
                world.turn(TYPED)
                requireNotNull(capture.lastBody)
            }
        }
        val tools = body.getValue("tools")
        val system = body.getValue("system").jsonArray
        val heavyFoods = system[2].jsonObject
        val header = heavyFoods.string("text").orEmpty().substringBefore("\n")
        val lines = heavyFoods.string("text").orEmpty().substringAfter("\n").lines()
        fun foods(count: Int) = JsonObject(heavyFoods + ("text" to JsonPrimitive("$header\n" + lines.take(count).joinToString("\n"))))
        fun message(role: String, content: List<JsonElement>) =
            buildJsonObject { put("role", role); put("content", JsonArray(content)) }
        val dot = message("user", listOf(RequestPlan.text(".")))

        val idle = CostMeter(null, table, canned = { "" })
        val (photo, ocr, lookup, digest) = World(config.context, idle, heavy = true).use { world ->
            world.loggedEntries(1)
            val ocr = DayLabelRouting.blocks(listOf(PhotoLabelRead(emptySet(), CostData.UNCLEAR_LABEL,
                LabelRules.read(CostData.UNCLEAR_LABEL))))
            val long = Lookups.trim((1..200).joinToString("\n") { "2026-01-01 lunch: Invented millet bowl $it, 320 kcal, 12 g protein" })
            val digest = MealPlanningContext(world.dao, HealthConnectGateway(config.context))
                .digest(world.settings, world.day, world.now.zone, world.now.toInstant()).text()
            Blocks(imageBlock(config.photos.meal()), ocr, long, RequestPlan.text(digest))
        }
        idle.close()

        return listOf(HAIKU, SONNET).flatMap { model ->
            fun count(systemBlocks: List<JsonElement>, messages: List<JsonElement>, withTools: Boolean = true): Long {
                val request = buildJsonObject {
                    put("model", model)
                    if (withTools) put("tools", tools)
                    if (systemBlocks.isNotEmpty()) put("system", JsonArray(systemBlocks))
                    put("messages", JsonArray(messages))
                }
                val connection = direct.open("${direct.base}/v1/messages/count_tokens", "POST")
                connection.doOutput = true
                connection.setRequestProperty("content-type", "application/json")
                connection.setRequestProperty("anthropic-version", "2023-06-01")
                connection.outputStream.use { it.write(request.toString().encodeToByteArray()) }
                check(connection.responseCode == 200) { "count_tokens refused" }
                return Json.parseToJsonElement(connection.inputStream.use { it.readBytes() }.decodeToString())
                    .jsonObject.getValue("input_tokens").jsonPrimitive.long
            }
            val result = mutableListOf<BlockSize>()
            fun add(block: String, tokens: Long, always: Boolean = false) { result += BlockSize(model, block, tokens, always) }
            val none = count(emptyList(), listOf(dot), withTools = false)
            val withTools = count(emptyList(), listOf(dot))
            add("tool definitions", withTools - none, true)
            val instructions = count(system.take(1), listOf(dot))
            add("static instructions", instructions - withTools, true)
            val profile = count(system.take(2), listOf(dot))
            add("profile block", profile - instructions, true)
            listOf(0, 10, 40).forEach { add("saved foods $it", count(system.take(2) + foods(it), listOf(dot)) - profile, true) }
            val all = system.take(2) + foods(40)
            val base = count(all, listOf(dot))
            listOf(0, 6, 12).forEach { n ->
                val history = CostData.exchanges(n).flatMap { (said, answered) ->
                    listOf(message("user", listOf(RequestPlan.text(said))), message("assistant", listOf(RequestPlan.text(answered))))
                }
                add("history $n exchanges", count(all, history + dot) - base)
            }
            val typed = body.getValue("messages").jsonArray.last().jsonObject.getValue("content").jsonArray.toList()
            add("new typed message", count(all, listOf(message("user", typed))) - base)
            add("one photo", count(all, listOf(message("user", listOf(RequestPlan.text("."), photo)))) - base)
            add("label OCR text", count(all, listOf(message("user", listOf(RequestPlan.text(".")) + ocr))) - base)
            val call = buildJsonObject {
                put("type", "tool_use"); put("id", "toolu_invented"); put("name", "get_food_log")
                putJsonObject("input") {}
            }
            val answer = buildJsonObject { put("type", "tool_result"); put("tool_use_id", "toolu_invented"); put("content", lookup) }
            add("lookup result at the 4,000 character trim",
                count(all, listOf(dot, message("assistant", listOf(call)), message("user", listOf(answer)))) - base)
            add("meal plan digest", count(all, listOf(message("user", listOf(RequestPlan.text("."), digest)))) - base)
            result
        }
    }

    private data class Blocks(val photo: JsonObject, val ocr: List<JsonObject>, val lookup: String, val digest: JsonObject)

    private fun report(spent: BigDecimal, blocks: List<BlockSize>): Report {
        val input = config.input
        val usable = input.fxInrPerUsd > 0
        val figures = rows.filter { !it.state.endsWith("_invalid") && it.usd != null }
            .groupBy { it.scenario to it.state }.map { (key, group) ->
                val usd = group.map { it.usd!! }
                val credits = group.mapNotNull { row -> row.chargedMicro?.let { it / 1_000_000.0 } }
                Figure(key.first, key.second, group.size, CostMath.median(usd), usd.max(),
                    CostMath.rupees(CostMath.median(usd), input, false), CostMath.rupees(CostMath.median(usd), input, true),
                    credits.takeIf { it.isNotEmpty() }?.let(CostMath::median), credits.maxOrNull())
            }
        val margins = if (!usable) emptyList() else CostMath.packs.map {
            PackMargin(it.id, CostMath.margin(it, input, false), CostMath.margin(it, input, true),
                CostMath.margin(it, input, false, CostMath.HIGH_FEE), CostMath.margin(it, input, true, CostMath.HIGH_FEE))
        }
        if (usable) {
            if (!CostMath.marginPasses(input)) failures += "a pack's margin is below 30%"
            warnings += CostMath.highFeeWarnings(input)
        }
        val states = CacheState.entries.associateBy { it.key }
        val medians = figures.mapNotNull { f -> f.medianCredits?.let { (f.scenario to states.getValue(f.state)) to it } }.toMap()
        val value = packValues(medians).map { Value(it.pack, it.buys, it.daysForReferenceDay, it.needsAcceptance) }
        rows.filter { it.scenario == "S8" }.takeIf { it.isNotEmpty() && it.none { row -> row.searches >= 3 } }
            ?.let { warnings += "no S8 run searched as often as allowed (3)" }
        val verdict = when {
            failures.isNotEmpty() -> "fail"
            incomplete.isNotEmpty() -> "incomplete"
            else -> "pass"
        }
        val report = Report(verdict, input.checkedOn, spent.toDouble(), input.fxInrPerUsd, input.forexMarkup,
            input.playFee, input.gstRate, input.invoiceTaxUnregistered, input.rateCard.version, input.officialPrices,
            failures.toList(), incomplete.toList(), warnings.toList(), zero, figures, margins, value, blocks)
        File(config.out, "report.json").writeText(Json { prettyPrint = true; encodeDefaults = true }.encodeToString(report))
        return report
    }

    private companion object {
        const val TYPED = "For lunch I had 2 rotis, a katori of dal and a bowl of curd rice"
        val STOP_REASONS = setOf("end_turn", "tool_use", "max_tokens", "refusal", "pause_turn", "stop_sequence",
            "model_context_window_exceeded")
    }
}
