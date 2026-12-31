package com.piyushdoorwar.ahaarly.cost

import com.piyushdoorwar.ahaarly.core.usage.UsageCall
import com.piyushdoorwar.ahaarly.core.usage.UsagePricing
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** MR-11 scoring on invented foods and numbers. Nothing here is a measurement. */
class PhotoScoreTest {
    private fun meal(id: String, indian: Boolean = true, counts: Boolean = true, kcal: Double = 400.0, mixed: Boolean = true) =
        TestPhoto(id, "$id.jpg", "meal", if (indian) "inventedset" else "otherset", if (counts) "weighed" else "estimate",
            "invented scale", counts, listOf(listOf("glim roti", "glim bread"), listOf("zorb dal")), listOf(listOf("pickle")),
            kcal, indian = indian, mixed = mixed)
    private fun label(id: String, counts: Boolean = true) = TestPhoto(id, "$id.jpg", "label", "homepacks", "printed",
        "invented pack", counts, listOf(listOf("oat clusters")), kcal = 168.0,
        printed = PrintedLabel(100.0, 40.0, mapOf("kcal" to 420.0, "protein_g" to 9.0, "sodium" to 310.0)), message = "I ate 40 g")
    private fun food(name: String, kcal: Double, vararg more: Pair<String, Double>) = ProposedFood(name, mapOf("kcal" to kcal) + more)
    private val both = listOf("Glim rotis", "Bowl of Zorb Dal")
    private fun answer(photo: TestPhoto, model: String, run: Int, kcal: Double = photo.kcal, names: List<String> = both, failed: Boolean = false) =
        PhotoAnswer(photo.id, model, run, names.map { food(it, kcal / names.size) }, failed = failed)

    /** 26 counted meals of which 20 are Indian, each answered twice by both models. [change] edits an answer. */
    private val set = (1..20).map { meal("in$it") } + (1..6).map { meal("west$it", indian = false) }
    private fun rows(photos: List<TestPhoto> = set, runs: Int = 2, change: (TestPhoto, String, Int) -> PhotoAnswer? =
        { photo, model, run -> answer(photo, model, run) }) =
        photos.flatMap { p -> listOf(HAIKU, SONNET).flatMap { m -> (1..runs).mapNotNull { r -> change(p, m, r)?.let { PhotoScore.score(p, it) } } } }
    private fun verdict(rows: List<AnswerScore>, photos: List<TestPhoto> = set, runs: Int = 2, stopped: String? = null) =
        PhotoScore.verdicts(photos, rows, runs, stopped).single()

    @Test fun `MR-11 main foods are matched by any of their names and the rest is invented`() {
        val photo = meal("a")
        val row = PhotoScore.score(photo, PhotoAnswer("a", HAIKU, 1, listOf(
            food("Glím Rotis (2)", 200.0), food("Mango pickle", 20.0), food("Invented soup", 100.0), food("invented  soup", 80.0)),
            drinks = listOf("Fizzlo")))
        assertEquals(2, row.mainFoods)
        assertEquals(1, row.found)
        assertEquals(2, row.invented) // the soup once and the drink; the pickle is known to be there
        assertEquals(0.0, row.kcalError!!, 1e-9)
        // Whole words only, and one item may name two foods.
        assertEquals(0, PhotoScore.score(photo, answer(photo, HAIKU, 1, names = listOf("Zorb dalia"))).found)
        assertEquals(2, PhotoScore.score(photo, answer(photo, HAIKU, 1, names = listOf("Zorb dal with glim bread"))).found)
    }

    @Test fun `MR-11 calorie error is a share of the true value and an answer without a proposal misses all of it`() {
        val photo = meal("a").copy(kcalLow = 300.0, kcalHigh = 500.0, known = mapOf("protein_g" to 10.0))
        assertEquals(0.25, PhotoScore.score(photo, answer(photo, HAIKU, 1, kcal = 500.0)).kcalError!!, 1e-9)
        assertEquals(true, PhotoScore.score(photo, answer(photo, HAIKU, 1, kcal = 500.0)).inRange)
        assertEquals(false, PhotoScore.score(photo, answer(photo, HAIKU, 1, kcal = 501.0)).inRange)
        val macro = PhotoScore.score(photo, PhotoAnswer("a", HAIKU, 1, listOf(food("Zorb dal", 1.0, "protein_g" to 12.0))))
        assertEquals(0.2, macro.knownErrors.getValue("protein_g"), 1e-9)
        val none = PhotoScore.score(photo, PhotoAnswer("a", HAIKU, 1, emptyList()))
        assertFalse(none.proposed)
        assertEquals(1.0, none.kcalError!!, 1e-9)
        // A failed answer earns nothing, whatever it held.
        val failed = PhotoScore.score(photo, answer(photo, HAIKU, 1, failed = true))
        assertTrue(failed.failed)
        assertEquals(0, failed.found)
        assertEquals(1.0, failed.kcalError!!, 1e-9)
    }

    @Test fun `MR-11 how answers ended and the three reply groups are counted, and other replies are not scored`() {
        val photo = meal("a").copy(kcalLow = 300.0, kcalHigh = 500.0, known = mapOf("protein_g" to 10.0))
        fun row(run: Int, names: List<String>, first: Ended, ended: Ended, replies: Int = 0, asListed: Boolean = true, mark: String? = null) =
            PhotoScore.score(photo, answer(photo, HAIKU, run, kcal = 2_000.0, names = names).copy(first = first, ended = ended,
                replies = replies, asListed = asListed, mark = mark))
        val rows = listOf(row(1, both, Ended.card, Ended.card, mark = PhotoScore.WRONG),
            row(2, both, Ended.question, Ended.card, 1, false, PhotoScore.RIGHT), row(3, both, Ended.text, Ended.card, 2),
            row(4, emptyList(), Ended.question, Ended.text, 3), row(5, emptyList(), Ended.cut_off, Ended.cut_off))
        assertNull(rows[1].kcalError)
        assertNull(rows[1].inRange)
        assertTrue(rows[1].knownErrors.isEmpty())
        assertEquals(0 to 0, rows[1].mainFoods to rows[1].found)
        assertEquals(4.0, rows[2].kcalError!!, 1e-9)
        val group = PhotoScore.group("meals", false, "all", HAIKU, rows)
        assertEquals(mapOf(Ended.card to 1, Ended.question to 2, Ended.text to 1, Ended.cut_off to 1), group.ended)
        assertEquals(listOf(1, 2, 2), listOf(group.cardAtOnce, group.cardAfterReply, group.noCard))
        assertEquals(listOf(1, 1, 4), listOf(group.markedRight, group.markedWrong, group.kcalScored))
        assertEquals(8, group.mainFoods)
        // Every row unscored: no average of nothing.
        assertEquals(0, PhotoScore.group("meals", false, "all", HAIKU, listOf(rows[1])).over50)
        assertEquals(PhotoScore.EARLY_SIGNAL, PhotoScore.verdicts(set, rows(), 2, null, replying = true).single().verdict)
    }

    @Test fun `MR-11 a photo is over 50 percent wrong by the mean of its answers`() {
        val photo = meal("a")
        fun over(first: Double, second: Double) = PhotoScore.group("meals", true, "all", HAIKU, listOf(first, second).mapIndexed { i, kcal ->
            PhotoScore.score(photo, answer(photo, HAIKU, i + 1, kcal = kcal)) }).over50
        assertEquals(0, over(600.0, 600.0))
        assertEquals(0, over(400.0, 700.0))
        assertEquals(1, over(610.0, 600.0))
    }

    @Test fun `MR-11 printed values are compared for the eaten amount within their rounding`() {
        val photo = label("l")
        fun right(kcal: Double, protein: Double?, sodium: Double?) = PhotoScore.score(photo, PhotoAnswer("l", HAIKU, 1, listOf(
            food("Oat clusters", kcal, *listOfNotNull(protein?.let { "protein_g" to it }, sodium?.let { "sodium" to it }).toTypedArray()))))
            .let { it.printedRight to it.printedValues }
        assertEquals(3 to 3, right(168.0, 3.6, 124.0))
        assertEquals(3 to 3, right(171.0, 3.7, 126.0))
        assertEquals(0 to 3, right(420.0, 9.0, 310.0)) // read, but not for the eaten amount
        assertEquals(1 to 3, right(168.0, 3.9, null))
    }

    @Test fun `MR-11 meals pass at each limit and fail just past it`() {
        assertEquals(PhotoScore.PASS, verdict(rows()).verdict)
        fun failures(vararg change: Pair<String, (GroupScore) -> GroupScore>) = change.map { (_, edit) ->
            val base = PhotoScore.group("meals", true, "all", SONNET, rows().filter { it.model == SONNET })
                .copy(foundShare = 0.90, invented = 3, medianKcalError = 0.20, over50 = 2, failedShare = 0.0)
            PhotoScore.mealFailures(edit(base), base)
        }
        failures("found" to { it.copy(foundShare = 0.85) }, "invented" to { it.copy(invented = 3) },
            "error" to { it.copy(medianKcalError = 0.25) }, "far off" to { it.copy(over50 = 3) },
            "failed" to { it.copy(failedShare = 0.10) }).forEach { assertEquals(emptyList<String>(), it) }
        assertEquals(listOf("finds fewer main foods", "invents more foods", "median calorie error is higher",
            "more photos over 50% wrong", "over 10% of answers fail"),
            failures("found" to { it.copy(foundShare = 0.849) }, "invented" to { it.copy(invented = 4) },
                "error" to { it.copy(medianKcalError = 0.251) }, "far off" to { it.copy(over50 = 4) },
                "failed" to { it.copy(failedShare = 0.101) }).map { it.single() })
    }

    @Test fun `MR-11 Indian plates must pass by themselves`() {
        // Two Indian plates far off on fast and one other meal far off on deep: 2 against 1 overall.
        val result = verdict(rows { photo, model, run ->
            val wrong = model == HAIKU && photo.id in setOf("in1", "in2") || model == SONNET && photo.id == "west1"
            answer(photo, model, run, kcal = if (wrong) 1_000.0 else 400.0)
        })
        assertEquals(PhotoScore.FAIL, result.verdict)
        assertEquals(listOf("Indian plates: more photos over 50% wrong"), result.reasons)
    }

    @Test fun `MR-11 answers that fail after corrections count against fast`() {
        val result = verdict(rows { photo, model, run ->
            answer(photo, model, run, failed = model == HAIKU && photo.id in setOf("in1", "in2", "in3", "in4", "west1", "west2") && run == 1)
        })
        assertEquals(PhotoScore.FAIL, result.verdict)
        assertTrue("over 10% of answers fail" in result.reasons)
    }

    @Test fun `MR-11 labels pass when fast reads as many printed values and are judged apart from meals`() {
        val labels = (1..6).map { label("l$it") }
        fun read(photo: TestPhoto, model: String, run: Int, right: Boolean) = PhotoAnswer(photo.id, model, run,
            listOf(food("Oat clusters", if (right) 168.0 else 100.0, "protein_g" to 3.6, "sodium" to 124.0)))
        val equal = rows(labels) { p, m, r -> read(p, m, r, right = true) }
        assertEquals(PhotoScore.PASS, verdict(equal, labels).verdict)
        val worse = rows(labels) { p, m, r -> read(p, m, r, right = m == SONNET || p.id != "l1" || r == 1) }
        assertEquals(PhotoScore.FAIL, verdict(worse, labels).verdict)
        val mixed = PhotoScore.verdicts(set + labels, rows() + worse, 2, null).associate { it.kind to it.verdict }
        assertEquals(mapOf("meals" to PhotoScore.PASS, "labels" to PhotoScore.FAIL), mixed)
    }

    @Test fun `MR-11 a run without weighed or printed truth is an early signal, never a pass`() {
        val web = (1..30).map { meal("web$it", counts = false) }
        assertEquals(PhotoScore.EARLY_SIGNAL, verdict(rows(web), web).verdict)
        val western = (1..30).map { meal("west$it", indian = false) }
        assertEquals(PhotoScore.EARLY_SIGNAL, verdict(rows(western), western).verdict)
        assertTrue("no weighed Indian plate" in verdict(rows(western), western).reasons)
        // Too few photos, or too few mixed plates.
        assertEquals(PhotoScore.EARLY_SIGNAL, verdict(rows(set.drop(1)), set.drop(1)).verdict)
        val plain = set.map { it.copy(mixed = false) }
        assertEquals(PhotoScore.EARLY_SIGNAL, verdict(rows(plain), plain).verdict)
        // Web photos never mix into the counted scores.
        val poor = rows(web) { p, m, r -> answer(p, m, r, kcal = if (m == HAIKU) 4_000.0 else 400.0) }
        assertEquals(PhotoScore.PASS, verdict(rows() + poor, set + web).verdict)
    }

    @Test fun `MR-11 a pack front is its own group and never a labels pass`() {
        val fronts = (1..6).map { label("f$it", counts = false).copy(printed = null, known = mapOf("protein_g" to 3.6)) }
        val result = verdict(rows(fronts), fronts)
        assertEquals("pack_fronts" to PhotoScore.EARLY_SIGNAL, result.kind to result.verdict)
        assertTrue(rows(fronts).all { it.printedValues == 0 && it.knownErrors.keys == setOf("protein_g") })
    }

    @Test fun `MR-11 a partial, stopped or single run is not a pass and only finished photos are compared`() {
        val partial = rows { p, m, r -> answer(p, m, r, kcal = if (p.id == "in1") 4_000.0 else 400.0).takeUnless { p.id == "in1" && m == SONNET && r == 2 } }
        assertEquals(PhotoScore.INCOMPLETE, verdict(partial).verdict)
        val groups = PhotoScore.groups(set, partial, 2).filter { it.source == "all" }
        assertEquals(listOf(25, 25), groups.map { it.photos })
        assertEquals(listOf(0, 0), groups.map { it.over50 })
        assertEquals(PhotoScore.INCOMPLETE, verdict(rows(), stopped = "spend_cap").verdict)
        assertEquals(PhotoScore.INCOMPLETE, verdict(rows(runs = 1), runs = 1).verdict)
        val web = (1..3).map { meal("web$it", counts = false) }
        assertEquals(PhotoScore.INCOMPLETE, verdict(emptyList(), web).verdict)
    }

    @Test fun `MR-11 scores are given for each source`() {
        val sources = PhotoScore.groups(set, rows(), 2).map { it.source }.distinct()
        assertEquals(listOf("all", "indian", "source:inventedset", "source:otherset"), sources)
    }

    @Test fun `MR-11 the photo list is checked before anything is sent`() {
        fun problems(vararg photos: TestPhoto) = PhotoScore.problems(PhotoManifest(1, photos = photos.toList()))
        assertEquals(emptyList<String>(), problems(meal("a"), label("b")))
        val broken = listOf(meal("a").copy(id = "Zorb Dal"), meal("a").copy(kind = "drink"), meal("a").copy(truth = "guess"),
            meal("a").copy(counts = true, truth = "estimate"), label("a").copy(printed = null), meal("a").copy(foods = emptyList()),
            meal("a").copy(foods = listOf(listOf("!"))), meal("a").copy(kcal = 0.0), meal("a").copy(kcalLow = 500.0, kcalHigh = 600.0),
            meal("a").copy(known = mapOf("glim_g" to 1.0)), meal("a").copy(message = "about 400 kcal"),
            meal("a").copy(source = ""), meal("a").copy(truthFrom = " "))
        broken.forEach { assertTrue(it.toString(), problems(it).isNotEmpty()) }
        // CM-04: a problem names no food.
        assertFalse(broken.flatMap { problems(it) }.any { "orb" in it || "lim" in it })
        assertTrue(problems(meal("a"), meal("a").copy(file = "b.jpg")).single().contains("same id"))
        assertTrue(problems(meal("a"), meal("b").copy(file = "./a.jpg")).single().contains("same file"))
        assertTrue(runCatching { PhotoScore.parse("""{"version":1,"photos":[],"extra":1}""") }.isFailure)
    }

    @Test fun `MR-11 the cap uses the app's active prices`() {
        val tokens = TokenCounts(input = 1_000, cacheWrite5m = 2_000, cacheRead = 3_000, output = 4_000)
        val long = tokens.copy(cacheRead = 200_000)
        for (model in listOf(HAIKU, SONNET)) for (t in listOf(tokens, long)) {
            val expected = requireNotNull(UsagePricing.cost(UsageCall(0, "chat", model, t.input, t.output, t.cacheWrite5m, t.cacheRead)))
            assertEquals(0, expected.compareTo(CostMath.usd(model, t, PhotoTestRun.PRICES)))
        }
    }
}
