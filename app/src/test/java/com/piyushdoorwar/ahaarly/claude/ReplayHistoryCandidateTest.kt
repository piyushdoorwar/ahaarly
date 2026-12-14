package com.piyushdoorwar.ahaarly.claude

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.*
import org.junit.Test

class ReplayHistoryCandidateTest {
    private fun message(role: String, content: String) = JsonObjectMessage(
        """{"role":"$role","content":$content}""")
    private fun text(role: String, value: String) = message(role, """[{"type":"text","text":"$value"}]""")
    private val photo = """{"type":"image","source":{"type":"base64","media_type":"image/jpeg","data":"AA=="}}"""
    private fun photoTurn() = message("user", """[{"type":"text","text":"2026-12-01: Invented oats 100 g; label 400 kcal."},$photo]""")
    private fun thread() = listOf(
        photoTurn(), text("assistant", "Label noted."), text("user", "A new question."),
        text("assistant", "Answered."), message("user", """[{"type":"text","text":"Current photo"},$photo]""")
    )

    @Test fun `CL-09b default and exact-context fallback preserve the original replay`() {
        val full = thread()
        assertSame(full, ReplayHistoryCandidate.select(full).messages)
        assertSame(full, ReplayHistoryCandidate.select(full, false).messages)
        val short = full.takeLast(2)
        assertSame(short, ReplayHistoryCandidate.select(short, true).messages)
    }

    @Test fun `CL-09b old photo omitted without changing text current image or local transcript`() {
        val full = thread()
        val before = full.map { it.json }
        val selected = ReplayHistoryCandidate.select(full, true)
        assertEquals(1, selected.omittedPhotos)
        assertEquals(full.drop(1), selected.messages.drop(1))
        val original = Json.parseToJsonElement(full.first().json).jsonObject.getValue("content").jsonArray
        val reduced = Json.parseToJsonElement(selected.messages.first().json).jsonObject.getValue("content").jsonArray
        assertEquals(original.first(), reduced.first())
        assertTrue(selected.messages.first().json.contains("local photo unchanged"))
        assertFalse(selected.messages.first().json.contains("base64"))
        assertEquals(before, full.map { it.json })
    }

    @Test fun `CL-09b tool outcomes including pending confirmed discarded and OCR remain exact`() {
        for (status in listOf("pending", "confirmed", "discarded")) {
            val call = message("assistant", """[{"type":"tool_use","id":"fixture","name":"propose_food_entries","input":{}}]""")
            val result = message("user", """[{"type":"tool_result","tool_use_id":"fixture","content":"$status; entry fixture; OCR values"},{"type":"text","text":"Correct the portion"}]""")
            val full = thread().take(2) + listOf(text("user", "Log this"), call, result,
                text("assistant", "Review"), text("user", "Independent next question"))
            val selected = ReplayHistoryCandidate.select(full, true)
            assertEquals(1, selected.omittedPhotos)
            assertEquals(full.drop(1), selected.messages.drop(1))
            // An image directly involved in a tool call stays available.
            val toolPhoto = listOf(photoTurn(), call, result, text("assistant", "Review"),
                text("user", "Next"), text("assistant", "Answer"), text("user", "Another"))
            assertSame(toolPhoto, ReplayHistoryCandidate.select(toolPhoto, true).messages)
        }
    }

    @Test fun `CL-09b signed thinking unfamiliar blocks and photo-only exchanges fall back`() {
        val signed = thread().toMutableList().apply {
            this[1] = message("assistant", """[{"type":"thinking","thinking":"fixture","signature":"fixture"},{"type":"text","text":"Noted"}]""")
        }
        assertSame(signed, ReplayHistoryCandidate.select(signed, true).messages)
        val unknown = thread().toMutableList().apply {
            this[1] = message("assistant", """[{"type":"future_block"}]""")
        }
        assertSame(unknown, ReplayHistoryCandidate.select(unknown, true).messages)
        val photoOnly = thread().toMutableList().apply { this[0] = message("user", "[$photo]") }
        assertSame(photoOnly, ReplayHistoryCandidate.select(photoOnly, true).messages)
        val cancelled = thread().dropLast(1)
        assertSame(cancelled, ReplayHistoryCandidate.select(cancelled, true).messages)
    }

    private fun settledFixture(): List<JsonObjectMessage> = listOf(
        text("user", "Invented oats 100 g on 2026-12-01. " + "Optional settled conversation. ".repeat(30)),
        text("assistant", "Recorded label: 400 kcal per 100 g. " + "Optional acknowledgement. ".repeat(30)),
    ) + thread()

    private fun attestation(full: List<JsonObjectMessage>, index: Int = 0) =
        ReplayHistoryCandidate.SettledExchange(index, full[index].json, full[index + 1].json,
            "Invented oats 100 g on 2026-12-01.", "Recorded label: 400 kcal per 100 g.")

    @Test fun `CL-09b extractive settled condensation preserves dates quantities sources and current turn`() {
        val full = settledFixture()
        val original = full.map { it.json }
        val candidate = ReplayHistoryCandidate.select(full, true, listOf(attestation(full)))
        assertEquals(2, candidate.condensedMessages)
        assertEquals(1, candidate.omittedPhotos)
        assertEquals(full.takeLast(4), candidate.messages.takeLast(4))
        assertTrue(candidate.messages[0].json.contains("Invented oats 100 g on 2026-12-01."))
        assertTrue(candidate.messages[1].json.contains("Recorded label: 400 kcal per 100 g."))
        assertTrue(candidate.messages.sumOf { it.json.length } < full.sumOf { it.json.length })
        assertEquals(original, full.map { it.json })
    }

    @Test fun `CL-09b invalid stale recent or fabricated condensation attestations fall back exactly`() {
        val full = settledFixture()
        val valid = attestation(full)
        for (invalid in listOf(valid.copy(originalUser = "stale"), valid.copy(retainedUserText = "Invented oats 200 g"),
            valid.copy(userIndex = -1), valid.copy(userIndex = full.lastIndex), attestation(full, 4))) {
            assertSame(full, ReplayHistoryCandidate.select(full, true, listOf(invalid)).messages)
        }
        assertSame(full, ReplayHistoryCandidate.select(full, true, listOf(valid, valid)).messages)
        assertSame(full, ReplayHistoryCandidate.select(full, false, listOf(valid)).messages)
    }

    @Test fun `CL-09b OCR and correction context is not eligible for condensation`() {
        for (marker in listOf("App label OCR photo 1", "App label photo fallback", "entry_id", "proposal_resolution")) {
            val full = settledFixture().toMutableList()
            full[0] = text("user", "Invented oats 100 g on 2026-12-01. " + marker)
            assertSame(full, ReplayHistoryCandidate.select(full, true, listOf(attestation(full))).messages)
        }
    }

    @Test fun `CL-09b exact context fixture matrix keeps dependent photos and tool outcomes`() {
        val original = settledFixture()
        for (question in listOf("What did the earlier label say?", "Log half the same food tomorrow",
            "Correct the previous entry", "Use the saved food instead", "Retry the cancelled turn",
            "Read the missing OCR field from the earlier photo")) {
            val full = original.dropLast(1) + text("user", question)
            assertSame(full, ReplayHistoryCandidate.select(full, false, listOf(attestation(full))).messages)
        }
    }
}

/** CL-09b paired experiment: compare only independently validated, matched observations.
 * Unknown costs, interrupted runs and invalid outputs cannot be dropped to claim savings.
 */
internal object ReplayExperiment {
    data class Sample(val model: String, val promptVersion: String, val input: Long,
        val output: Long, val cacheWrite: Long, val cacheRead: Long, val elapsedMs: Long,
        val firstPassValid: Boolean, val complete: Boolean = true) {
        fun cost(): java.math.BigDecimal? = if (!complete) null else
            com.piyushdoorwar.ahaarly.core.usage.UsagePricing.cost(
                com.piyushdoorwar.ahaarly.core.usage.UsageCall(0, "chat", model, input, output, cacheWrite, cacheRead))
    }

    data class PairResult(val baseline: Sample, val candidate: Sample) {
        val comparable: Boolean get() = baseline.complete && candidate.complete &&
            baseline.model == candidate.model && baseline.promptVersion == candidate.promptVersion &&
            baseline.elapsedMs >= 0 && candidate.elapsedMs >= 0 &&
            baseline.cost() != null && candidate.cost() != null
        val qualityPreserved: Boolean get() = comparable && baseline.firstPassValid && candidate.firstPassValid
    }
    data class Report(val pairs: Int, val comparable: Int, val baselineValid: Int, val candidateValid: Int,
        val baselineCostPerSuccess: java.math.BigDecimal?, val candidateCostPerSuccess: java.math.BigDecimal?,
        val savingsFraction: java.math.BigDecimal?, val eligibleForFurtherReview: Boolean)

    fun report(pairs: List<PairResult>): Report {
        val comparable = pairs.count { it.comparable }
        val baselineValid = pairs.count { it.baseline.complete && it.baseline.firstPassValid }
        val candidateValid = pairs.count { it.candidate.complete && it.candidate.firstPassValid }
        fun perSuccess(samples: List<Sample>, valid: Int): java.math.BigDecimal? {
            if (pairs.isEmpty() || comparable != pairs.size || valid == 0) return null
            return samples.fold(java.math.BigDecimal.ZERO) { sum, row -> sum + requireNotNull(row.cost()) }
                .divide(java.math.BigDecimal.valueOf(valid.toLong()), 12, java.math.RoundingMode.HALF_UP)
        }
        val baseline = perSuccess(pairs.map { it.baseline }, baselineValid)
        val candidate = perSuccess(pairs.map { it.candidate }, candidateValid)
        val savings = if (baseline != null && baseline.signum() > 0 && candidate != null)
            java.math.BigDecimal.ONE - candidate.divide(baseline, 12, java.math.RoundingMode.HALF_UP) else null
        return Report(pairs.size, comparable, baselineValid, candidateValid, baseline, candidate, savings,
            pairs.isNotEmpty() && pairs.all { it.qualityPreserved } && savings != null && savings.signum() > 0)
    }
}

class ReplayExperimentTest {
    private val baseline = ReplayExperiment.Sample("claude-haiku-5-5", "2026-12-12.1",
        1000, 100, 0, 0, 100, true)
    private val reduced = baseline.copy(input = 500, elapsedMs = 80)

    @Test fun `CL-09b paired cost includes cache and output and never claims success for incomplete observations`() {
        val pair = ReplayExperiment.PairResult(baseline, reduced)
        val good = ReplayExperiment.report(listOf(pair))
        assertTrue(good.eligibleForFurtherReview)
        assertTrue(requireNotNull(good.savingsFraction).signum() > 0)
        val cacheHeavy = reduced.copy(cacheWrite = 10000)
        assertFalse(ReplayExperiment.report(listOf(ReplayExperiment.PairResult(baseline, cacheHeavy))).eligibleForFurtherReview)
        val failed = ReplayExperiment.report(listOf(pair, ReplayExperiment.PairResult(baseline, reduced.copy(firstPassValid = false))))
        assertEquals(1, failed.candidateValid)
        assertFalse(failed.eligibleForFurtherReview)
        assertNotNull(failed.candidateCostPerSuccess)
        for (incomplete in listOf(reduced.copy(complete = false), reduced.copy(model = "unknown"),
            reduced.copy(promptVersion = "different"))) {
            val report = ReplayExperiment.report(listOf(pair, ReplayExperiment.PairResult(baseline, incomplete)))
            assertEquals(1, report.comparable)
            assertNull(report.savingsFraction)
            assertFalse(report.eligibleForFurtherReview)
        }
        assertFalse(ReplayExperiment.report(emptyList()).eligibleForFurtherReview)
    }
}
