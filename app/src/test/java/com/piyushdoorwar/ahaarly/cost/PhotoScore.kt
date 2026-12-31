package com.piyushdoorwar.ahaarly.cost

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import java.io.File
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** MR-11: the pure half of the photo test: the photo list, its checks and the scoring. Test code only. */

/** What is printed on the pack, per [per] g or ml, and how much of it the message says was eaten. */
@Serializable
data class PrintedLabel(val per: Double, val eaten: Double, val values: Map<String, Double>)

/** One photo. The format is described in scripts/photo_model_test.sh. */
@Serializable
data class TestPhoto(
    val id: String,
    val file: String,
    /** `meal` or `label`. A label photo without [printed] shows no nutrition panel: a pack front. */
    val kind: String,
    val source: String,
    /** `weighed`, `printed`, `database` or `estimate`. */
    val truth: String,
    /** Where the true or expected value came from. Never sent or printed. */
    val truthFrom: String,
    val counts: Boolean,
    /** Each main food as a list of names it may be given. */
    val foods: List<List<String>>,
    /** In the photo but not a main food: neither asked for nor invented. */
    val others: List<List<String>> = emptyList(),
    /** For everything eaten. */
    val kcal: Double,
    val kcalLow: Double? = null,
    val kcalHigh: Double? = null,
    /** Other known totals for everything eaten, by nutrient key. */
    val known: Map<String, Double> = emptyMap(),
    val printed: PrintedLabel? = null,
    /** Sent with the photo, exactly as a user would type it. */
    val message: String = "",
    val indian: Boolean = false,
    val mixed: Boolean = false,
) {
    val group: PhotoGroup get() = when {
        kind == "meal" -> PhotoGroup.MEALS
        printed != null -> PhotoGroup.LABELS
        else -> PhotoGroup.PACK_FRONTS
    }
}

@Serializable
data class PhotoManifest(val version: Int, val note: String = "", val photos: List<TestPhoto>)

enum class PhotoGroup(val key: String) { MEALS("meals"), LABELS("labels"), PACK_FRONTS("pack_fronts") }

/** One proposed food as the review card would show it: totals for what was eaten. */
data class ProposedFood(val name: String, val amounts: Map<String, Double>, val portion: String = "")

/** MR-11: how an answer ended, as one fixed word and never its text. */
enum class Ended { card, question, text, cut_off, rejected, other }

/** What one model did with one photo message. [failed]: still rejected after the app's corrections (SK-05). */
data class PhotoAnswer(
    val photo: String, val model: String, val run: Int, val foods: List<ProposedFood>, val drinks: List<String> = emptyList(),
    val failed: Boolean = false, val requests: Int = 1, val tokens: TokenCounts = TokenCounts(), val usd: Double = 0.0,
    val elapsedMs: Long = 0, val chargedMicro: Long? = null, val first: Ended? = null, val ended: Ended? = null,
    /** `--reply`: messages sent after the photo; [asListed] when each was the Enter text; [mark] is the operator's. */
    val replies: Int = 0, val asListed: Boolean = true, val mark: String? = null,
)

/** CM-04: one written row. Ids, scores, token counts, cost and time only. */
@Serializable
data class AnswerScore(
    val photo: String, val group: String, val source: String, val counts: Boolean, val model: String, val run: Int,
    val mainFoods: Int, val found: Int, val invented: Int, val proposed: Boolean, val failed: Boolean,
    /** [first] is how the photo's own answer ended, [ended] the last one: the same unless there were replies. */
    val first: Ended, val ended: Ended, val replies: Int, val mark: String?,
    /** Null when a reply changed what was eaten: then only the operator's mark counts. */
    val kcalError: Double?, val inRange: Boolean?, val knownErrors: Map<String, Double>,
    val printedValues: Int, val printedRight: Int, val requests: Int,
    val input: Long, val cacheWrite: Long, val cacheRead: Long, val output: Long, val usd: Double, val elapsedMs: Long,
    val chargedMicro: Long?,
)

/** One model over one group of photos. Shares are 0 to 1. */
@Serializable
data class GroupScore(
    val group: String, val counts: Boolean, val source: String, val model: String, val photos: Int, val answers: Int,
    val mainFoods: Int, val found: Int, val foundShare: Double, val invented: Int, val medianKcalError: Double,
    /** How the first answers ended. */
    val ended: Map<Ended, Int>,
    val cardAtOnce: Int, val cardAfterReply: Int, val noCard: Int, val markedRight: Int, val markedWrong: Int, val kcalScored: Int,
    val over50: Int, val inRange: Int?, val medianKnownErrors: Map<String, Double>,
    val printedValues: Int, val printedRight: Int, val failed: Int, val failedShare: Double, val noProposal: Int,
    val usd: Double, val medianMs: Double, val promptTokens: Long, val outputTokens: Long,
)

@Serializable
data class KindVerdict(val kind: String, val verdict: String, val reasons: List<String>)

object PhotoScore {
    const val PASS = "PASS"
    const val FAIL = "FAIL"
    const val EARLY_SIGNAL = "EARLY SIGNAL"
    const val INCOMPLETE = "INCOMPLETE"
    const val RIGHT = "right"
    const val WRONG = "wrong"

    // MR-11, Default: the photo set and the pass limits.
    const val RUNS = 2
    const val MIN_MEALS = 26
    const val MIN_INDIAN = 20
    const val MIN_MIXED = 8
    const val MIN_LABELS = 6
    const val FOUND_MARGIN = 0.05
    const val KCAL_MARGIN = 0.05
    const val FAR_OFF = 0.50
    const val EXTRA_FAR_OFF = 1
    const val MAX_FAILED = 0.10
    private const val EPS = 1e-9

    private val id = Regex("[a-z0-9][a-z0-9_-]{0,31}")
    private val truths = setOf("weighed", "printed", "database", "estimate")
    private val tellsCalories = Regex("""\b(k?cal|calories?|kj)\b""", RegexOption.IGNORE_CASE)

    /** Unknown fields are refused, so a misspelt one is not silently ignored. */
    fun parse(text: String): PhotoManifest = Json.decodeFromString(text)

    /** Fixed phrases with a photo's id or position, never its foods or values (CM-04). */
    fun problems(manifest: PhotoManifest, folder: File? = null): List<String> = buildList {
        if (manifest.version != 1) add("version is not 1")
        if (manifest.photos.isEmpty()) add("no photos")
        manifest.photos.forEachIndexed { index, photo ->
            val valid = id.matches(photo.id)
            fun bad(what: String) { add("${if (valid) photo.id else "photo ${index + 1}"}: $what") }
            if (!valid) bad("id must be 1 to 32 of a-z, 0-9, - and _")
            if (!id.matches(photo.source)) bad("source must be 1 to 32 of a-z, 0-9, - and _")
            if (photo.kind !in setOf("meal", "label")) bad("kind must be meal or label")
            if (photo.truth !in truths) bad("truth must be weighed, printed, database or estimate")
            if (photo.truthFrom.isBlank()) bad("truthFrom is empty")
            if (photo.counts && !(photo.kind == "meal" && photo.truth in setOf("weighed", "printed") ||
                    photo.kind == "label" && photo.truth == "printed" && photo.printed != null))
                bad("only a weighed or printed meal, or a label with its printed values, can count towards a pass")
            if (photo.foods.isEmpty() || (photo.foods + photo.others).any { names -> names.isEmpty() || names.any { fold(it).isEmpty() } })
                bad("every food needs at least one name, and there must be a main food")
            if (!photo.kcal.isFinite() || photo.kcal <= 0) bad("kcal must be above 0")
            if ((photo.kcalLow == null) != (photo.kcalHigh == null) ||
                photo.kcalLow != null && photo.kcalHigh != null && photo.kcal !in photo.kcalLow..photo.kcalHigh)
                bad("kcalLow and kcalHigh go together, around kcal")
            if (photo.known.any { (key, value) -> key == "kcal" || NutrientCatalog[key] == null || !value.isFinite() || value < 0 })
                bad("known has an unknown nutrient key or a bad value")
            photo.printed?.let { label ->
                if (photo.kind != "label") bad("only a label photo has printed values")
                if (!(label.per > 0) || !(label.eaten > 0) || label.values.isEmpty() ||
                    label.values.any { (key, value) -> NutrientCatalog[key] == null || !value.isFinite() || value < 0 })
                    bad("printed needs per, eaten and values with known nutrient keys")
            }
            if (photo.message.length > 300) bad("message is over 300 characters")
            if (tellsCalories.containsMatchIn(photo.message)) bad("the message must not tell the calories")
            if (folder != null) {
                val file = File(folder, photo.file)
                val inside = !File(photo.file).isAbsolute && file.canonicalFile.startsWith(folder.canonicalFile)
                if (!inside) bad("file must be a path inside the photo folder")
                else if (!file.isFile) bad("file not found")
            }
        }
        if (manifest.photos.map { it.id }.distinct().size != manifest.photos.size) add("two photos have the same id")
        if (manifest.photos.map { File(it.file).normalize() }.distinct().size != manifest.photos.size) add("two photos have the same file")
    }

    /** Lower case words without accents, punctuation or a plural s. */
    fun fold(text: String): String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").split(Regex("[^\\p{L}\\p{N}]+")).filter(String::isNotEmpty)
        .joinToString(" ") { if (it.length > 3 && it.endsWith("s") && !it.endsWith("ss")) it.dropLast(1) else it }

    private fun named(answer: String, names: List<String>) = names.any { " ${fold(it)} " in " ${fold(answer)} " }

    /** Right when within 2% of the printed value for the eaten amount, or within its rounding. */
    fun printedRight(key: String, expected: Double, actual: Double?): Boolean {
        val rounding = if (key == "kcal") 1.0 else if (NutrientCatalog[key]?.unit?.symbol == "g") 0.1 else 0.5
        return actual != null && abs(actual - expected) <= max(expected * 0.02, rounding) + EPS
    }

    fun score(photo: TestPhoto, answer: PhotoAnswer): AnswerScore {
        val scored = answer.asListed
        val foods = if (answer.failed) emptyList() else answer.foods
        val names = foods.map { it.name } + if (answer.failed) emptyList() else answer.drinks
        fun total(key: String): Double? = foods.mapNotNull { it.amounts[key] }.takeIf { it.isNotEmpty() }?.sum()
        // An answer without a proposal gives no calories, so all of them are missing: a 100% error.
        val kcal = total("kcal") ?: 0.0
        val printed = photo.printed?.values.orEmpty().takeIf { scored }.orEmpty()
        val ended = answer.ended ?: if (answer.failed) Ended.rejected else if (names.isNotEmpty()) Ended.card else Ended.other
        val share = photo.printed?.let { it.eaten / it.per } ?: 1.0
        return AnswerScore(photo.id, photo.group.key, photo.source, photo.counts, answer.model, answer.run,
            mainFoods = if (scored) photo.foods.size else 0,
            found = if (!scored) 0 else photo.foods.count { food -> names.any { named(it, food) } },
            invented = if (!scored) 0 else names.filter { name -> (photo.foods + photo.others).none { named(name, it) } }.map(::fold).distinct().size,
            proposed = names.isNotEmpty(), failed = answer.failed,
            first = answer.first ?: ended, ended = ended, replies = answer.replies, mark = answer.mark,
            kcalError = (abs(kcal - photo.kcal) / photo.kcal).takeIf { scored },
            inRange = photo.kcalLow?.takeIf { scored }?.let { kcal >= it && kcal <= photo.kcalHigh!! },
            knownErrors = photo.known.filterValues { scored && it > 0 }.mapValues { (key, value) -> abs((total(key) ?: 0.0) - value) / value },
            printedValues = printed.size,
            printedRight = printed.count { (key, value) -> printedRight(key, value * share, total(key)) },
            requests = answer.requests, input = answer.tokens.input,
            cacheWrite = answer.tokens.cacheWrite5m + answer.tokens.cacheWrite1h, cacheRead = answer.tokens.cacheRead,
            output = answer.tokens.output, usd = answer.usd, elapsedMs = answer.elapsedMs, chargedMicro = answer.chargedMicro)
    }

    fun group(name: String, counts: Boolean, source: String, model: String, rows: List<AnswerScore>): GroupScore {
        val photos = rows.groupBy { it.photo }.values
        // One error per photo: the mean of its answers.
        fun median(value: (AnswerScore) -> Double?) =
            photos.mapNotNull { photo -> photo.mapNotNull(value).takeIf { it.isNotEmpty() }?.average() }
                .takeIf { it.isNotEmpty() }?.let(CostMath::median)
        val main = rows.sumOf { it.mainFoods }
        return GroupScore(name, counts, source, model, photos.size, rows.size, main, rows.sumOf { it.found },
            share(rows.sumOf { it.found }, main), rows.sumOf { it.invented }, median { it.kcalError } ?: 0.0,
            Ended.entries.associateWith { word -> rows.count { it.first == word } }.filterValues { it > 0 },
            rows.count { it.ended == Ended.card && it.replies == 0 }, rows.count { it.ended == Ended.card && it.replies > 0 },
            rows.count { it.ended != Ended.card }, rows.count { it.mark == RIGHT }, rows.count { it.mark == WRONG },
            rows.count { it.kcalError != null },
            photos.count { photo -> photo.mapNotNull { it.kcalError }.let { it.isNotEmpty() && it.average() > FAR_OFF + EPS } },
            rows.mapNotNull { it.inRange }.takeIf { it.isNotEmpty() }?.count { it },
            rows.flatMap { it.knownErrors.keys }.distinct().sorted().associateWith { key -> median { it.knownErrors[key] } ?: 0.0 },
            rows.sumOf { it.printedValues }, rows.sumOf { it.printedRight },
            rows.count { it.failed }, share(rows.count { it.failed }, rows.size), rows.count { !it.proposed },
            rows.sumOf { it.usd }, CostMath.median(rows.map { it.elapsedMs.toDouble() }.ifEmpty { listOf(0.0) }),
            rows.sumOf { it.input + it.cacheWrite + it.cacheRead }, rows.sumOf { it.output })
    }

    private fun share(part: Int, whole: Int) = if (whole == 0) 0.0 else part.toDouble() / whole

    val BOTH = listOf(HAIKU, SONNET)

    /** Photos every model asked answered as often as asked; a comparison on anything else would be lopsided. */
    fun complete(photos: List<TestPhoto>, rows: List<AnswerScore>, runs: Int, models: List<String> = BOTH): Set<String> = photos.map { it.id }.filter { id ->
        models.all { model ->
            (1..runs).all { run -> rows.any { it.photo == id && it.model == model && it.run == run } }
        }
    }.toSet()

    /** Every group as a whole, then by source, for both models; counted and other photos never mix. */
    fun groups(photos: List<TestPhoto>, rows: List<AnswerScore>, runs: Int, models: List<String> = BOTH): List<GroupScore> {
        val usable = complete(photos, rows, runs, models)
        return PhotoGroup.entries.flatMap { group -> listOf(true, false).flatMap { counts ->
            val chosen = photos.filter { it.group == group && it.counts == counts && it.id in usable }
            val sets = listOf("all" to chosen) +
                listOf("indian" to chosen.filter { it.indian }).filter { group == PhotoGroup.MEALS && it.second.isNotEmpty() } +
                chosen.groupBy { "source:${it.source}" }.toSortedMap().toList()
            sets.filter { it.second.isNotEmpty() }.flatMap { (name, set) ->
                val ids = set.map { it.id }.toSet()
                models.map { model ->
                    group(group.key, counts, name, model, rows.filter { it.photo in ids && it.model == model })
                }
            }
        } }
    }

    /** MR-11, Meals pass: why fast did not keep up with deep; empty when it did. */
    fun mealFailures(fast: GroupScore, deep: GroupScore): List<String> = buildList {
        if (fast.foundShare < deep.foundShare - FOUND_MARGIN - EPS) add("finds fewer main foods")
        if (fast.invented > deep.invented) add("invents more foods")
        if (fast.medianKcalError > deep.medianKcalError + KCAL_MARGIN + EPS) add("median calorie error is higher")
        if (fast.over50 > deep.over50 + EXTRA_FAR_OFF) add("more photos over 50% wrong")
        if (fast.failedShare > MAX_FAILED + EPS) add("over 10% of answers fail")
    }

    /**
     * Meals and labels are judged separately. [stopped] is a fixed category when the run ended early.
     * A pack front belongs to neither: it has no printed panel to read, so it is an early signal.
     */
    fun verdicts(photos: List<TestPhoto>, rows: List<AnswerScore>, runs: Int, stopped: String?,
        models: List<String> = BOTH, replying: Boolean = false): List<KindVerdict> {
        val usable = complete(photos, rows, runs, models)
        val groups = groups(photos, rows, runs, models)
        fun of(group: PhotoGroup, source: String, model: String) =
            groups.single { it.group == group.key && it.counts && it.source == source && it.model == model }
        return PhotoGroup.entries.mapNotNull { group ->
            val all = photos.filter { it.group == group }
            if (all.isEmpty()) return@mapNotNull null
            val missing = all.count { it.id !in usable }
            val counted = all.filter { it.counts }
            val short = buildList {
                if (replying) add("its questions were answered by hand")
                if (models != BOTH) add("only the fast model was asked, so nothing is compared")
                if (counted.isEmpty()) add("no photo of this kind has a weighed or printed true value")
                else if (group == PhotoGroup.MEALS) {
                    if (counted.none { it.indian }) add("no weighed Indian plate")
                    if (counted.size < MIN_MEALS) add("fewer than $MIN_MEALS counted meals")
                    if (counted.count { it.indian } < MIN_INDIAN) add("fewer than $MIN_INDIAN counted Indian plates")
                    if (counted.count { it.indian && it.mixed } < MIN_MIXED) add("fewer than $MIN_MIXED counted mixed plates")
                } else if (counted.size < MIN_LABELS) add("fewer than $MIN_LABELS counted labels")
            }
            fun result(verdict: String, reasons: List<String>) = KindVerdict(group.key, verdict, reasons)
            when {
                missing > 0 || stopped != null -> result(INCOMPLETE,
                    listOfNotNull(stopped?.let { "stopped: $it" }, "$missing of ${all.size} photos unfinished"))
                short.isNotEmpty() -> result(EARLY_SIGNAL, short)
                runs < RUNS -> result(INCOMPLETE, listOf("a pass needs $RUNS answers a photo from each model"))
                group == PhotoGroup.LABELS -> {
                    val fast = of(group, "all", HAIKU)
                    val deep = of(group, "all", SONNET)
                    if (fast.printedRight >= deep.printedRight) result(PASS, emptyList())
                    else result(FAIL, listOf("reads fewer printed values correctly"))
                }
                else -> {
                    val failures = mealFailures(of(group, "all", HAIKU), of(group, "all", SONNET)) +
                        mealFailures(of(group, "indian", HAIKU), of(group, "indian", SONNET)).map { "Indian plates: $it" }
                    result(if (failures.isEmpty()) PASS else FAIL, failures)
                }
            }
        }
    }
}
