package com.piyushdoorwar.ahaarly.cost

import android.content.Context
import com.piyushdoorwar.ahaarly.core.chat.ChoiceQuestion
import com.piyushdoorwar.ahaarly.core.chat.PROMPT_VERSION
import com.piyushdoorwar.ahaarly.core.chat.PhotoRouting
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.core.chat.SkillLimits
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigDecimal
import java.util.Base64
import java.util.Locale
import javax.imageio.ImageIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

/** MR-11: numbers, ids and fixed phrases only (CM-04). */
@Serializable
data class PhotoReport(
    val date: String, val fast: String, val deep: String, val promptVersion: String, val runs: Int, val capUsd: Double,
    val spentUsd: Double, val stopped: String?, val verdicts: List<KindVerdict>, val groups: List<GroupScore>,
)

/** MR-11, `--reply`: what was said and shown for one test photo, for the check after the run. */
@Serializable
internal data class TalkTurn(val claude: String?, val question: String?, val options: List<String>, val reply: String)

@Serializable
internal data class TalkFood(val name: String, val portion: String, val amounts: Map<String, Double>)

@Serializable
internal data class TalkRecord(val photo: String, val model: String, val run: Int, val ended: Ended, val turns: List<TalkTurn>,
    val lastText: String?, val foods: List<TalkFood>, val drinks: List<String>)

data class PhotoEstimate(val answers: Int, val typicalUsd: Double, val highUsd: Double)

internal class PhotoTestConfig(
    val context: Context,
    val folder: File,
    val manifest: PhotoManifest,
    /** Null for a dry run. */
    val upstream: Upstream?,
    /** Null writes nothing. */
    val out: File?,
    val runs: Int = PhotoScore.RUNS,
    val capUsd: BigDecimal = BigDecimal("4"),
    val minIntervalMs: Long = 0,
    /** MR-11: fast alone is an early signal; a pass needs both. */
    val models: List<String> = PhotoScore.BOTH,
    /** `--reply`: the operator answers what is asked. A dry run needs only [replying]. */
    val talk: PhotoTalk? = null,
    val replying: Boolean = talk != null,
    val log: (String) -> Unit = ::println,
)

/** MR-11: the same photo message to both models through the app's own day chat, then the scores. */
internal class PhotoTestRun(private val config: PhotoTestConfig) {
    private val photos = config.manifest.photos
    private fun say(text: String) = config.log("MR $text")
    private fun num(value: Double, digits: Int = 2) = String.format(Locale.ROOT, "%.${digits}f", value)

    companion object {
        /** The active rate card, version 1 (HA-23), equal to the official prices in spec 46. */
        val PRICES = PriceTable(10.0, mapOf(
            HAIKU to Prices(0.10, 0.125, 0.20, 0.01, 0.50),
            HAIKU_LONG to Prices(0.50, 0.625, 1.00, 0.05, 2.50),
            SONNET to Prices(2.00, 2.50, 4.00, 0.10, 10.00),
        ))
        private const val TYPICAL_OUTPUT = 1_500L
        private const val HIGH_OUTPUT = 3_000L
        private const val OPERATOR = "operator"
        /** Refusals that a second try cannot change. */
        private val FINAL = setOf(400, 401, 403, 404, 413)

        /** Text at [charsPerToken] and 28 px image patches (the provider's vision page). Not a count. */
        fun promptTokens(body: JsonObject, charsPerToken: Double): Long {
            var image = 0L
            var chars = 0L
            fun walk(element: JsonElement) {
                when (element) {
                    is JsonArray -> element.forEach(::walk)
                    is JsonObject -> if (element.string("type") == "base64") {
                        image += imageTokens(Base64.getDecoder().decode(element.string("data")))
                    } else element.forEach { (key, value) -> chars += key.length + 4; walk(value) }
                    is JsonPrimitive -> chars += element.content.length + 2
                }
            }
            walk(body)
            return image + (chars / charsPerToken).toLong()
        }

        private fun imageTokens(jpeg: ByteArray): Long {
            val size = requireNotNull(ImageIO.read(ByteArrayInputStream(jpeg))) { "image" }
            return ((size.width + 27) / 28).toLong() * ((size.height + 27) / 28)
        }

        /** The hard cap: every prompt token written to the cache and the whole output allowance used. */
        fun reserve(body: JsonObject): BigDecimal = CostMath.usd(requireNotNull(body.string("model")),
            TokenCounts(cacheWrite5m = promptTokens(body, 2.0), output = body["max_tokens"]!!.jsonPrimitive.long), PRICES)
    }

    private fun routing(model: String) = PhotoRouting(mealOnFast = model == HAIKU, labelOnFast = model == HAIKU)

    /** Checks that every photo opens and counts what would be sent, with an answer made here. No network call. */
    fun dryRun(): PhotoEstimate = runBlocking {
        say("dry run: no network call, nothing is written")
        var typical = 0.0
        var high = 0.0
        var warm = false
        for (photo in photos) {
            val body = CostMeter(null, PRICES, canned = { CostFixtures.textReply(HAIKU) }).use { meter ->
                World(config.context, meter, heavy = false, photoRouting = routing(HAIKU)).use { world ->
                    world.photoTurn(photo.message, File(config.folder, photo.file))
                    requireNotNull(meter.lastBody)
                }
            }
            check("base64" in body.toString()) { "${photo.id}: the photo is not in the request" }
            val shared = promptTokens(JsonObject(body - "messages"), 3.5)
            val turn = promptTokens(JsonObject(mapOf("messages" to body.getValue("messages"))), 3.5)
            repeat(config.runs) {
                for (model in config.models) {
                    fun usd(tokens: TokenCounts) = CostMath.usd(model, tokens, PRICES).toDouble()
                    typical += usd(if (warm) TokenCounts(cacheWrite5m = turn, cacheRead = shared, output = TYPICAL_OUTPUT)
                        else TokenCounts(cacheWrite5m = shared + turn, output = TYPICAL_OUTPUT))
                    // Nothing shared is cached, and every answer needs one correction round.
                    high += usd(TokenCounts(cacheWrite5m = shared + turn, output = HIGH_OUTPUT)) +
                        usd(TokenCounts(cacheWrite5m = HIGH_OUTPUT, cacheRead = shared + turn, output = HIGH_OUTPUT))
                    // Three replies, each writing the whole chat again, on fast.
                    if (config.replying) high += PhotoTalk.MOST * CostMath.usd(HAIKU,
                        TokenCounts(cacheWrite5m = shared + turn + PhotoTalk.MOST * HIGH_OUTPUT, output = HIGH_OUTPUT), PRICES).toDouble()
                }
                warm = true
            }
        }
        PhotoEstimate(photos.size * config.runs * config.models.size, typical, high).also { describe(it) }
    }

    private fun describe(estimate: PhotoEstimate) {
        say("photos=${photos.size} runsPerModel=${config.runs} answers=${estimate.answers}")
        for (group in PhotoGroup.entries) {
            val all = photos.filter { it.group == group }
            if (all.isNotEmpty()) say("group=${group.key} photos=${all.size} counted=${all.count { it.counts }} " +
                "indian=${all.count { it.indian }} mixed=${all.count { it.mixed }} sources=${all.map { it.source }.distinct().size} " +
                "mainFoods=${all.sumOf { it.foods.size }} printedValues=${all.sumOf { it.printed?.values?.size ?: 0 }}")
        }
        val used = photos.map { File(config.folder, it.file).canonicalFile }.toSet()
        val unused = config.folder.walk().filter { it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp") }
            .count { it.canonicalFile !in used }
        if (unused > 0) say("photos in the folder but not in the list, so not used: $unused")
        say("estimate, not a measurement: typical USD ${num(estimate.typicalUsd)}, high USD ${num(estimate.highUsd)} " +
            "(nothing cached and one correction for every answer${if (config.replying) ", and 3 replies for every photo" else ""}); cap USD ${num(config.capUsd.toDouble())}")
        if (estimate.highUsd > config.capUsd.toDouble()) say("the high estimate is over the cap: such a run would stop INCOMPLETE")
        // What a finished run could be called, from the photo list alone.
        PhotoScore.verdicts(photos, photos.flatMap { photo -> config.models.flatMap { model -> (1..config.runs).map { run ->
            PhotoScore.score(photo, PhotoAnswer(photo.id, model, run, emptyList())) } } }, config.runs, null, config.models, config.replying).forEach {
            if (it.verdict == PhotoScore.EARLY_SIGNAL) say("${it.kind}: will be an ${it.verdict}, never a pass (${it.reasons.joinToString("; ")})")
            else if (it.verdict == PhotoScore.INCOMPLETE) say("${it.kind}: cannot pass (${it.reasons.joinToString("; ")})")
            else say("${it.kind}: can pass or fail")
        }
    }

    private val rows = mutableListOf<AnswerScore>()

    fun execute(date: java.time.LocalDate = java.time.LocalDate.now()): PhotoReport = runBlocking {
        config.out?.mkdirs()
        val upstream = requireNotNull(config.upstream)
        var stopped: String? = null
        var spent = BigDecimal.ZERO
        CostMeter(upstream, PRICES, config.capUsd, config.minIntervalMs, reserve = ::reserve).use { meter ->
            run@ for ((index, photo) in photos.withIndex()) for (run in 1..config.runs) for (model in config.models) {
                if (config.talk?.stopped == true) { stopped = OPERATOR; break@run }
                var answer: PhotoAnswer? = null
                talked = false
                // A request that the provider dropped is tried once more; a wrong answer never is.
                repeat(2) { if (answer == null && stopped == null && !talked) {
                    answer = ask(meter, index + 1, photo, model, run)
                    stopped = meter.stopped ?: OPERATOR.takeIf { config.talk?.stopped == true } ?: "request_refused".takeIf { answer == null && meter.lastErrorStatus in FINAL }
                } }
                answer?.let { record(PhotoScore.score(photo, it)) } ?: say("${photo.id} ${label(model)} run=$run no answer")
                if (stopped != null) break@run
            }
            spent = meter.spent
        }
        val report = PhotoReport(date.toString(), HAIKU, if (SONNET in config.models) SONNET else "not asked", PROMPT_VERSION, config.runs, config.capUsd.toDouble(),
            spent.toDouble(), stopped, PhotoScore.verdicts(photos, rows, config.runs, stopped, config.models, config.replying),
            PhotoScore.groups(photos, rows, config.runs, config.models))
        config.out?.let { File(it, "report.json").writeText(pretty.encodeToString(report)) }
        print(report)
        report
    }

    private val pretty = Json { prettyPrint = true; encodeDefaults = true }

    /** What the app got for one message; null when the network, the provider or the cap ended it, not the model. */
    private class Sent(val calls: List<Call>, val ended: Ended, val completed: Boolean)

    /** [model] is the only one that may answer. Its second try (MR-13) runs as in the app; asked for directly, deep has none. */
    private suspend fun send(meter: CostMeter, world: World, model: String, message: suspend () -> String?): Sent? {
        meter.begin()
        meter.onlyModel = model
        meter.refusedModel = false
        val errorsBefore = meter.errorCount
        var completed = false
        val failure = try {
            message().also { completed = it == null }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // Never the message: it can carry provider text (CL-15).
        }
        val calls = meter.end()
        // An answer that the provider let another model write says nothing about this one.
        if (calls.isEmpty() || calls.any { it.usd == null || it.servedModel != model }) return null
        if (!meter.refusedModel && (meter.stopped != null || meter.errorCount > errorsBefore)) return null
        return Sent(calls, when {
            meter.refusedModel || failure == ReplyFailure.CORRECTION_LIMIT || meter.lastBody?.let(::toldToStop) == true -> Ended.rejected
            failure == ReplyFailure.CUT_OFF -> Ended.cut_off
            !completed -> Ended.other
            else -> world.proposal().let { (foods, drinks) -> when {
                foods.isNotEmpty() || drinks.isNotEmpty() -> Ended.card
                asked(world) != null -> Ended.question
                !world.lastReply()?.text.isNullOrBlank() -> Ended.text
                else -> Ended.other
            } }
        }, completed)
    }

    private suspend fun asked(world: World) =
        world.lastReply()?.let { ChoiceQuestion.fromBlocks(Json.parseToJsonElement(it.api_content).jsonArray) }

    /** The operator has replied about this photo, so it is not asked again from the start. */
    private var talked = false

    /** Null when there is no answer to score: see [send], or the operator stopped. */
    private suspend fun ask(meter: CostMeter, number: Int, photo: TestPhoto, model: String, run: Int): PhotoAnswer? =
        World(config.context, meter, heavy = false, photoRouting = routing(model)).use { world ->
            val talk = config.talk
            val file = File(config.folder, photo.file)
            talk?.photo(number, photos.size, file, label(model))
            val sent = mutableListOf(send(meter, world, model) { world.photoTurn(photo.message, file) } ?: return null)
            var replies = 0
            val turns = mutableListOf<TalkTurn>()
            var asListed = true
            while (talk != null && replies < PhotoTalk.MOST && sent.last().ended in setOf(Ended.question, Ended.text)) {
                val said = world.lastReply()?.text
                val question = asked(world)
                val reply = talk.reply(said, question) ?: return null
                turns += TalkTurn(said, question?.question?.question, question?.question?.options.orEmpty().map { it.label }, reply.text)
                talked = true
                replies++
                asListed = asListed && reply.asListed
                talk.note("Sending your reply...")
                // MR-03: a typed message goes to fast, whichever model read the photo.
                sent += send(meter, world, HAIKU) { world.followUp(reply.text, reply.choice) }
                    ?: (if (meter.stopped == null) send(meter, world, HAIKU) { world.followUpAgain() } else null)
                    ?: return null.also { talk.note("No answer came back. This photo is not scored.") }
            }
            val ended = sent.last().ended
            val (foods, drinks) = if (ended == Ended.card) world.proposal() else emptyList<ProposedFood>() to emptyList()
            if (talk != null && ended == Ended.card) {
                talked = true
                talk.card(foods, drinks)
            } else talk?.note("No card. The last answer ended as: ${ended.name}")
            // For the later check only: this file, never the test's own output, which Gradle keeps.
            if (talk != null) config.out?.let { File(it, "cards.jsonl").appendText(Json.encodeToString(TalkRecord(photo.id, model, run, ended, turns,
                if (ended == Ended.card) null else world.lastReply()?.text,
                foods.map { food -> TalkFood(food.name, food.portion, food.amounts) }, drinks)) + "\n") }
            val calls = sent.flatMap { it.calls }
            meter.charges(calls)
            PhotoAnswer(photo.id, model, run, foods, drinks, ended == Ended.rejected || !sent.last().completed,
                calls.size, calls.fold(TokenCounts()) { sum, call -> sum + call.tokens }, calls.sumOf { it.usd!! }.toDouble(),
                calls.sumOf { it.elapsedMs }, calls.map { it.chargedMicro }.takeIf { null !in it }?.sumOf { it!! },
                sent.first().ended, ended, replies, asListed)
        }

    /** SK-05: the app has answered a rejected call with its stop instruction, so the corrections are used up. */
    private fun toldToStop(body: JsonObject): Boolean = body.getValue("messages").jsonArray
        .mapNotNull { it.jsonObject["content"] as? JsonArray }.flatten().map { it.jsonObject }
        .filter { it.string("type") == "tool_result" && (it["is_error"] as? JsonPrimitive)?.booleanOrNull == true }
        .any { result -> nextStep(result.string("content").orEmpty()) == STOP }

    private fun nextStep(result: String) =
        runCatching { Json.parseToJsonElement(result).jsonObject.string("next") }.getOrNull()

    private val STOP = nextStep(SkillLimits.errorResult(listOf("invented"), stop = true))

    private fun label(model: String) = if (model == HAIKU) "fast" else "deep"

    private fun record(row: AnswerScore) {
        rows += row
        config.out?.let { File(it, "answers.jsonl").appendText(Json.encodeToString(row) + "\n") }
        say("${row.photo} ${label(row.model)} run=${row.run} found=${row.found}/${row.mainFoods} invented=${row.invented} " +
            "kcalError=${row.kcalError?.let(::percent) ?: "notScored"}" + (if (row.printedValues > 0) " printed=${row.printedRight}/${row.printedValues}" else "") +
            " ended=${row.ended.name}" + (if (row.replies > 0) " replies=${row.replies} first=${row.first.name}" else "") +
            (if (row.failed) " failed" else if (!row.proposed) " noProposal" else "") +
            " requests=${row.requests} usd=${num(row.usd, 4)} ms=${row.elapsedMs}")
    }

    private fun percent(share: Double) = "${num(share * 100, 0)}%"

    private fun print(report: PhotoReport) {
        report.groups.forEach { g ->
            say("scores ${g.group}${if (g.counts) "" else " early-signal"} ${g.source} ${label(g.model)}: photos=${g.photos} " +
                "answers=${g.answers} found=${g.found}/${g.mainFoods} (${percent(g.foundShare)}) invented=${g.invented} " +
                "medianKcalError=${percent(g.medianKcalError)} over50=${g.over50}" +
                (g.inRange?.let { " inRange=$it" } ?: "") +
                g.medianKnownErrors.entries.joinToString("") { (key, error) -> " ${key}Error=${percent(error)}" } +
                (if (g.printedValues > 0) " printed=${g.printedRight}/${g.printedValues}" else "") +
                " ended=" + g.ended.entries.joinToString(",") { (word, count) -> "${word.name}:$count" } +
                (if (config.replying) " cardAtOnce=${g.cardAtOnce} cardAfterReply=${g.cardAfterReply} noCard=${g.noCard} " +
                    "kcalScored=${g.kcalScored}" else "") +
                " failed=${g.failed} noProposal=${g.noProposal} usd=${num(g.usd, 4)} medianMs=${num(g.medianMs, 0)} " +
                "promptTokens=${g.promptTokens} outputTokens=${g.outputTokens}")
        }
        say("date=${report.date} fast=${report.fast} deep=${report.deep} prompt=${report.promptVersion} " +
            "spentUsd=${num(report.spentUsd, 4)}" + (report.stopped?.let { " stopped=$it" } ?: ""))
        report.verdicts.forEach { say("RESULT ${it.kind}: ${it.verdict}" + it.reasons.joinToString("; ").let { r -> if (r.isEmpty()) "" else " ($r)" }) }
        say("limits of this test: research photos are often taken from above in good light and may have been seen in training, so real use can be worse")
    }
}
