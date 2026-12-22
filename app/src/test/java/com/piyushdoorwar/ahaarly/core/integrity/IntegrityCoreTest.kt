package com.piyushdoorwar.ahaarly.core.integrity

import com.piyushdoorwar.ahaarly.core.credits.CreditsCacheScope
import com.piyushdoorwar.ahaarly.core.credits.CreditsSummary
import com.piyushdoorwar.ahaarly.core.credits.RememberedCredits
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrityConfigTest {
    private fun summary(integrity: String?) = """{"balanceCredits":1,"lots":[],
        "today":{"usedMicro":0,"dailyCapMicro":10000000,"remainingCapMicro":10000000,"resetsAt":"2026-12-21T18:30:00Z"},
        "approximateCosts":{"available":false},"currentTermsVersion":"2026-12-16","termsAccepted":true""" +
        (if (integrity == null) "" else ""","integrity":$integrity""") + "}"

    private val on = """{"cloudProjectNumber":"123456789012","aiWaitMs":800,"voucherWaitMs":2000}"""

    @Test fun `PI-07 a valid integrity object is On with its project number and waits`() {
        assertEquals(IntegrityConfig.On(123456789012, 800, 2_000), IntegrityConfig.fromSummary(summary(on)))
        assertEquals(IntegrityConfig.On(7, 450, 1_200), IntegrityConfig.fromSummary(
            summary("""{"cloudProjectNumber":"7","aiWaitMs":450,"voucherWaitMs":1200}""")))
    }

    @Test fun `PI-07 missing, null or a bad project number is Off`() {
        assertEquals("missing", IntegrityConfig.Off, IntegrityConfig.fromSummary(summary(null)))
        assertEquals("null", IntegrityConfig.Off, IntegrityConfig.fromSummary(summary("null")))
        listOf("\"\"", "\"12a4\"", "\"123456789012345678901\"", "\"1234567890123456789\"", "\"0123\"", "\"0\"", "\" 123\"", "\"-12\"", "123456789012", "null").forEach {
            assertEquals(it, IntegrityConfig.Off, IntegrityConfig.fromSummary(
                summary("""{"cloudProjectNumber":$it,"aiWaitMs":800,"voucherWaitMs":2000}""")))
        }
        assertEquals("not an object", IntegrityConfig.Off, IntegrityConfig.fromSummary(summary("\"on\"")))
        assertEquals("not JSON", IntegrityConfig.Off, IntegrityConfig.fromSummary("{"))
        assertEquals("18 digits", IntegrityConfig.On(123_456_789_012_345_678, 800, 2_000),
            IntegrityConfig.fromSummary(summary("""{"cloudProjectNumber":"123456789012345678"}""")))
    }

    @Test fun `PI-07 waits are clamped to 100 to 3000 ms and missing or non-integer waits take the default`() {
        fun waits(ai: String?, voucher: String?): IntegrityConfig {
            val fields = listOfNotNull("\"cloudProjectNumber\":\"42\"", ai?.let { "\"aiWaitMs\":$it" },
                voucher?.let { "\"voucherWaitMs\":$it" })
            return IntegrityConfig.fromSummary(summary(fields.joinToString(",", "{", "}")))
        }
        assertEquals(IntegrityConfig.On(42, 100, 3_000), waits("0", "10000"))
        assertEquals(IntegrityConfig.On(42, 800, 2_000), waits(null, null))
        assertEquals(IntegrityConfig.On(42, 800, 2_000), waits("\"900\"", "1500.5"))
        assertEquals(IntegrityConfig.On(42, 800, 2_000), waits("true", "null"))
        assertEquals(IntegrityConfig.On(42, 100, 3_000), waits("-5", "99999999999999999999999"))
        assertEquals(IntegrityConfig.On(42, 100, 3_000), waits("100", "3000"))
    }

    @Test fun `PI-06 the remembered summary keeps integrity, so a cold start reads the same configuration`() {
        val fresh = CreditsSummary.decode(summary(on))
        assertEquals(IntegrityConfig.On(123456789012, 800, 2_000), IntegrityConfig.fromIntegrity(fresh.integrity))
        val scope = CreditsCacheScope("account-a", "generation-1")
        val raw = Json.encodeToString(RememberedCredits.serializer(), RememberedCredits.from(scope, fresh))
        val restored = Json.decodeFromString(RememberedCredits.serializer(), raw).forScope(scope)
        assertEquals(IntegrityConfig.On(123456789012, 800, 2_000), IntegrityConfig.fromIntegrity(restored?.integrity))

        val off = CreditsSummary.decode(summary("null"))
        assertNull(off.integrity)
        assertEquals(IntegrityConfig.Off, IntegrityConfig.fromIntegrity(off.integrity))
        assertEquals("no summary ever loaded", IntegrityConfig.Off, IntegrityConfig.fromIntegrity(null))
        assertEquals("an older cache without the field",
            IntegrityConfig.Off, IntegrityConfig.fromIntegrity(CreditsSummary.decode(summary(null)).integrity))
        assertEquals("an unexpected shape never fails the summary",
            IntegrityConfig.Off, IntegrityConfig.fromIntegrity(CreditsSummary.decode(summary("[1,2]")).integrity))
    }

    @Test fun `PI-13 each action has its own wait`() {
        val config = IntegrityConfig.On(1, 300, 1_500)
        assertEquals(300, config.waitMs(IntegrityAction.AI_REQUEST))
        assertEquals(1_500, config.waitMs(IntegrityAction.VOUCHER_REDEEM))
    }

    @Test fun `PI-03 wire values`() {
        assertEquals(listOf("ai_request", "voucher_redeem", "play_purchase"), IntegrityAction.entries.map { it.wire })
    }
}

class IntegrityRequestHashTest {
    @Test fun `PI-12 the shared vectors`() {
        val id = "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f"
        assertEquals("d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10",
            IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, id))
        assertEquals("d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10",
            IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, id.uppercase()))
        assertEquals("84899424662fb0a6e515dd200308472578e47a82a3863cbb97d060799699fcf1",
            IntegrityRequestHash.compute(IntegrityAction.VOUCHER_REDEEM, id))
        assertEquals("fc8e732bc9c09f7634e0be29d522ee9ec197b9e4c1238c3319c3a15cecebe1c2",
            IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, "00000000-0000-4000-8000-000000000001"))
        assertNull(IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, "not-a-uuid"))
    }

    @Test fun `PI-12 anything but a UUID gives no hash`() {
        listOf(null, "", "tap-1", "3f2b8c1e5d4a4e7b9c0d1a2b3c4d5e6f", "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6", "{3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f}")
            .forEach { assertNull(it, IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, it)) }
    }

    @Test fun `PI-12 the hash is 64 lowercase hex characters`() {
        val hash = IntegrityRequestHash.compute(IntegrityAction.VOUCHER_REDEEM, java.util.UUID.randomUUID().toString())!!
        assertTrue(Regex("^[0-9a-f]{64}$").matches(hash))
    }
}

class IntegrityErrorCodeTest {
    @Test fun `PI-13 normalise passes valid names and turns anything else into UNKNOWN`() {
        listOf("NETWORK_ERROR", "TIMEOUT", "PROVIDER_NOT_READY", "A", "X".repeat(64), "ERR_9")
            .forEach { assertEquals(it, IntegrityErrorCode.normalise(it)) }
        listOf(null, "", "network_error", "NETWORK-ERROR", "NETWORK ERROR", "X".repeat(65), "ERR\n", "ÉRROR")
            .forEach { assertEquals("$it", "UNKNOWN", IntegrityErrorCode.normalise(it)) }
    }

    @Test fun `PI-13 the Play library's standard error codes map to their names`() {
        assertEquals("NETWORK_ERROR", IntegrityErrorCode.nameOf(-3))
        assertEquals("TOO_MANY_REQUESTS", IntegrityErrorCode.nameOf(-8))
        assertEquals("CLOUD_PROJECT_NUMBER_IS_INVALID", IntegrityErrorCode.nameOf(-16))
        assertEquals("CLIENT_TRANSIENT_ERROR", IntegrityErrorCode.nameOf(-18))
        assertEquals("INTEGRITY_TOKEN_PROVIDER_INVALID", IntegrityErrorCode.nameOf(-19))
        assertEquals("INTERNAL_ERROR", IntegrityErrorCode.nameOf(-100))
        assertNull(IntegrityErrorCode.nameOf(0))
        assertNull(IntegrityErrorCode.nameOf(-4))
        assertEquals("UNKNOWN", IntegrityErrorCode.normalise(IntegrityErrorCode.nameOf(-999)))
    }

    @Test fun `PI-13 transient prepare errors`() {
        listOf("NETWORK_ERROR", "TOO_MANY_REQUESTS", "GOOGLE_SERVER_UNAVAILABLE", "CLIENT_TRANSIENT_ERROR", "INTERNAL_ERROR")
            .forEach { assertTrue(it, IntegrityErrorCode.isTransient(it)) }
        listOf("API_NOT_AVAILABLE", "CLOUD_PROJECT_NUMBER_IS_INVALID", "PLAY_STORE_NOT_FOUND", "UNKNOWN", null)
            .forEach { assertFalse("$it", IntegrityErrorCode.isTransient(it)) }
    }
}

class IntegrityHeadersTest {
    @Test fun `PI-14 a token gives the token and the wait`() {
        assertEquals(mapOf("Ahaarly-Integrity-Token" to "abc.DEF-_=", "Ahaarly-Integrity-Ms" to "120"),
            IntegrityHeaders.of(IntegrityResult.Token("abc.DEF-_="), 120))
    }

    @Test fun `PI-14 an error gives the normalised code and the wait, never a token`() {
        assertEquals(mapOf("Ahaarly-Integrity-Error" to "TIMEOUT", "Ahaarly-Integrity-Ms" to "800"),
            IntegrityHeaders.of(IntegrityResult.Error("TIMEOUT"), 800))
        assertEquals(mapOf("Ahaarly-Integrity-Error" to "UNKNOWN", "Ahaarly-Integrity-Ms" to "0"),
            IntegrityHeaders.of(IntegrityResult.Error("bad code"), 0))
    }

    @Test fun `PI-14 Off adds nothing and the wait is clamped to 0 to 60000`() {
        assertEquals(emptyMap<String, String>(), IntegrityHeaders.of(IntegrityResult.Off, 50))
        assertEquals("0", IntegrityHeaders.of(IntegrityResult.Error("X"), -5)["Ahaarly-Integrity-Ms"])
        assertEquals("60000", IntegrityHeaders.of(IntegrityResult.Token("t"), 90_000)["Ahaarly-Integrity-Ms"])
        listOf(IntegrityResult.Token("t"), IntegrityResult.Error("X")).forEach {
            val headers = IntegrityHeaders.of(it, 1)
            assertFalse(headers.containsKey("Ahaarly-Integrity-Token") && headers.containsKey("Ahaarly-Integrity-Error"))
        }
    }

    @Test fun `PI-15 a token never shows in toString`() {
        assertFalse(IntegrityResult.Token("secret-token").toString().contains("secret-token"))
    }
}

class IntegrityPreparePolicyTest {
    private val t0: Instant = Instant.parse("2026-12-21T06:00:00Z")
    private fun at(seconds: Long): Instant = t0.plusSeconds(seconds)
    private fun decide(now: Instant, state: IntegrityPrepareState) = IntegrityPreparePolicy.decide(now, state)
    private val prepare = IntegrityPrepareDecision.Prepare
    private val wait = IntegrityPrepareDecision.Wait
    private val day = IntegrityPreparePolicy.istDay(t0)

    @Test fun `PI-11 rule 1 a prepare in flight waits`() {
        assertEquals(wait, decide(at(3_600), IntegrityPrepareState(prepareInFlight = true)))
    }

    @Test fun `PI-11 rule 2 ten attempts this IST day wait`() {
        val state = IntegrityPrepareState(lastAttemptAt = t0, attemptsToday = 10, attemptsDay = day)
        assertEquals(wait, decide(at(3_600), state))
        assertEquals(prepare, decide(at(3_600), state.copy(attemptsToday = 9)))
    }

    @Test fun `PI-11 the day count resets at midnight IST, not at 04-00 or midnight UTC`() {
        // 23:58 IST on 21 December is 18:28 UTC; midnight IST is 18:30 UTC.
        val last = Instant.parse("2026-12-21T18:28:00Z")
        val state = IntegrityPrepareState(lastAttemptAt = last, attemptsToday = 10,
            attemptsDay = IntegrityPreparePolicy.istDay(last))
        assertEquals("23:59:59 IST, still the 21st", wait, decide(Instant.parse("2026-12-21T18:29:59Z"), state))
        assertEquals("00:00:30 IST on the 22nd", prepare, decide(Instant.parse("2026-12-21T18:30:30Z"), state))
        val previousUtcDay = IntegrityPrepareState(lastAttemptAt = Instant.parse("2026-12-20T20:00:00Z"),
            attemptsToday = 10, attemptsDay = java.time.LocalDate.parse("2026-12-21"))
        assertEquals("00:30 UTC on the 21st is still the 21st in IST", wait,
            decide(Instant.parse("2026-12-21T00:30:00Z"), previousUtcDay))
        val next = state.started(Instant.parse("2026-12-21T18:30:30Z"))
        assertEquals(1, next.attemptsToday)
        assertEquals(java.time.LocalDate.parse("2026-12-22"), next.attemptsDay)
        val sameDay = state.copy(attemptsToday = 3).started(Instant.parse("2026-12-21T18:29:00Z"))
        assertEquals(4, sameDay.attemptsToday)
    }

    @Test fun `PI-11 rule 3 transient failures retry after 5, 10 and 20 seconds, then wait`() {
        val base = IntegrityPrepareState(lastAttemptAt = t0, attemptsToday = 1, attemptsDay = day)
        val one = base.copy(consecutiveTransientFailures = 1)
        assertEquals(wait, decide(at(4), one))
        assertEquals(prepare, decide(at(5), one))
        val two = base.copy(consecutiveTransientFailures = 2)
        assertEquals(wait, decide(at(9), two))
        assertEquals(prepare, decide(at(10), two))
        val three = base.copy(consecutiveTransientFailures = 3)
        assertEquals(wait, decide(at(19), three))
        assertEquals(prepare, decide(at(20), three))
        val four = base.copy(consecutiveTransientFailures = 4)
        assertEquals(wait, decide(at(86_400), four))
        assertEquals("a configuration change ends the wait", prepare, decide(at(86_400), four.configurationChanged()))
    }

    @Test fun `PI-11 rule 3 counts consecutive transient failures from the state transitions`() {
        var state = IntegrityPrepareState().started(t0)
        state = state.failed("NETWORK_ERROR")
        assertEquals(1, state.consecutiveTransientFailures)
        state = state.started(at(5)).failed("TOO_MANY_REQUESTS")
        assertEquals(2, state.consecutiveTransientFailures)
        state = state.started(at(15)).succeeded(at(16))
        assertEquals(0, state.consecutiveTransientFailures)
        assertTrue(state.providerHeld)
    }

    @Test fun `PI-11 rule 4 a non-retryable failure waits until restart or a configuration change`() {
        val state = IntegrityPrepareState().started(t0).failed("CLOUD_PROJECT_NUMBER_IS_INVALID")
        assertTrue(state.nonRetryableFailure)
        assertEquals(wait, decide(at(3 * 86_400), state))
        assertEquals(wait, decide(at(3 * 86_400), state.copy(consecutiveTransientFailures = 1)))
        assertEquals(prepare, decide(at(60), state.configurationChanged()))
        assertEquals("a restart is a new state", prepare, decide(at(1), IntegrityPrepareState()))
    }

    @Test fun `PI-11 rule 5 no provider prepares at once or 60 seconds after the last attempt`() {
        assertEquals(prepare, decide(t0, IntegrityPrepareState()))
        val tried = IntegrityPrepareState(lastAttemptAt = t0, attemptsToday = 1, attemptsDay = day)
        assertEquals(wait, decide(at(59), tried))
        assertEquals(prepare, decide(at(60), tried))
        assertEquals("a dropped provider", wait, decide(at(30), tried.succeeded(t0).providerDropped()))
        assertEquals(prepare, decide(at(60), tried.succeeded(t0).providerDropped()))
    }

    @Test fun `PI-11 rule 6 a provider 6 hours old is refreshed, at most once a minute`() {
        val held = IntegrityPrepareState(providerHeld = true, providerPreparedAt = t0, lastAttemptAt = t0,
            attemptsToday = 1, attemptsDay = day)
        val sixHours = Duration.ofHours(6).seconds
        assertEquals(wait, decide(at(sixHours - 1), held))
        assertEquals(prepare, decide(at(sixHours), held))
        assertEquals(wait, decide(at(sixHours + 30), held.copy(lastAttemptAt = at(sixHours))))
    }

    @Test fun `PI-11 rule 7 a fresh provider waits`() {
        val held = IntegrityPrepareState(providerHeld = true, providerPreparedAt = t0, lastAttemptAt = t0,
            attemptsToday = 1, attemptsDay = day)
        assertEquals(wait, decide(at(120), held))
    }

    @Test fun `PI-11 a failed refresh keeps the old provider in use`() {
        val held = IntegrityPrepareState(providerHeld = true, providerPreparedAt = t0).started(at(21_600))
        val failed = held.failed("NETWORK_ERROR")
        assertTrue(failed.providerHeld)
        assertFalse(failed.prepareInFlight)
        assertEquals(prepare, decide(at(21_605), failed))
    }
}
