package com.piyushdoorwar.ahaarly.core.integrity

import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tester's black-box acceptance tests for spec 42 (Play Integrity, log-only), written from the
 * spec and the public entry points only.
 */
class PlayIntegrityAcceptanceTest {

    // ---------- PI-07 configuration parsing ----------

    private fun summary(integrity: String?): String =
        if (integrity == null) """{"balanceMicro":0}""" else """{"balanceMicro":0,"integrity":$integrity}"""

    private fun on(number: String, extra: String = """"aiWaitMs":800,"voucherWaitMs":2000"""): IntegrityConfig =
        IntegrityConfig.fromSummary(summary("""{"cloudProjectNumber":"$number",$extra}"""))

    @Test
    fun `PI-07 missing integrity is Off`() {
        assertEquals(IntegrityConfig.Off, IntegrityConfig.fromSummary(summary(null)))
    }

    @Test
    fun `PI-07 null integrity is Off`() {
        assertEquals(IntegrityConfig.Off, IntegrityConfig.fromSummary(summary("null")))
        assertEquals(IntegrityConfig.Off, IntegrityConfig.fromIntegrity(null))
        assertEquals(IntegrityConfig.Off, IntegrityConfig.fromIntegrity(JsonNull))
    }

    @Test
    fun `PI-07 empty project number is Off`() {
        assertEquals(IntegrityConfig.Off, on(""))
    }

    @Test
    fun `PI-07 letters or signs in project number are Off`() {
        for (bad in listOf("12a4", "abc", "-123", "+123", " 123", "123 ", "1_000", "1.5", "１２３")) {
            assertEquals("number '$bad'", IntegrityConfig.Off, on(bad))
        }
    }

    @Test
    fun `PI-07 19 20 and 21 digit project numbers are Off`() {
        assertEquals("19 digits, fits a Long", IntegrityConfig.Off, on(Long.MAX_VALUE.toString()))
        assertEquals("19 digits", IntegrityConfig.Off, on("1000000000000000000"))
        assertEquals("19 nines", IntegrityConfig.Off, on("9".repeat(19)))
        assertEquals("20 digits", IntegrityConfig.Off, on("12345678901234567890"))
        assertEquals("21 digits", IntegrityConfig.Off, on("123456789012345678901"))
    }

    @Test
    fun `PI-07 a leading zero or zero itself is Off`() {
        for (bad in listOf("0", "00", "0123", "0123456789012", "000000000000000001")) {
            assertEquals("number '$bad'", IntegrityConfig.Off, on(bad))
        }
    }

    @Test
    fun `PI-07 a JSON number project number is Off`() {
        for (number in listOf("123456789012", "7", "1.23456789012E11", "123456789012.0")) {
            assertEquals(
                "cloudProjectNumber $number",
                IntegrityConfig.Off,
                IntegrityConfig.fromSummary(summary("""{"cloudProjectNumber":$number,"aiWaitMs":800,"voucherWaitMs":2000}""")),
            )
        }
    }

    @Test
    fun `PI-07 a project number of another JSON type is Off`() {
        for (value in listOf("null", "true", "[\"123\"]", "{\"n\":\"123\"}")) {
            assertEquals(
                "cloudProjectNumber $value",
                IntegrityConfig.Off,
                IntegrityConfig.fromSummary(summary("""{"cloudProjectNumber":$value,"aiWaitMs":800,"voucherWaitMs":2000}""")),
            )
        }
    }

    @Test
    fun `PI-07 missing project number is Off`() {
        assertEquals(IntegrityConfig.Off, IntegrityConfig.fromSummary(summary("""{"aiWaitMs":800,"voucherWaitMs":2000}""")))
    }

    @Test
    fun `PI-07 one to eighteen digit project numbers are On`() {
        assertEquals(IntegrityConfig.On(7, 800, 2000), on("7"))
        assertEquals(IntegrityConfig.On(1, 800, 2000), on("1"))
        assertEquals(IntegrityConfig.On(123456789012L, 800, 2000), on("123456789012"))
        assertEquals(IntegrityConfig.On(999_999_999_999_999_999L, 800, 2000), on("9".repeat(18)))
        assertEquals(IntegrityConfig.On(100_000_000_000_000_000L, 800, 2000), on("100000000000000000"))
        assertEquals(IntegrityConfig.On(102030405060708090L, 800, 2000), on("102030405060708090"))
    }

    @Test
    fun `PI-07 the spec example string number gives On with every default wait`() {
        val config = IntegrityConfig.fromSummary(summary("""{"cloudProjectNumber":"123456789012"}"""))
        assertEquals(IntegrityConfig.On(123456789012L, 800, 2000, 2000), config)
    }

    @Test
    fun `PI-07 wait 0 becomes 100 and 10000 becomes 3000`() {
        assertEquals(IntegrityConfig.On(42, 100, 3000), on("42", """"aiWaitMs":0,"voucherWaitMs":10000"""))
        assertEquals(IntegrityConfig.On(42, 3000, 100), on("42", """"aiWaitMs":10000,"voucherWaitMs":0"""))
    }

    @Test
    fun `PI-07 wait clamp edges 99 100 3000 3001 and negative`() {
        assertEquals(IntegrityConfig.On(42, 100, 3000), on("42", """"aiWaitMs":100,"voucherWaitMs":3000"""))
        assertEquals(IntegrityConfig.On(42, 100, 3000), on("42", """"aiWaitMs":99,"voucherWaitMs":3001"""))
        assertEquals(IntegrityConfig.On(42, 100, 100), on("42", """"aiWaitMs":-5,"voucherWaitMs":-99999"""))
        assertEquals(
            IntegrityConfig.On(42, 3000, 3000),
            on("42", """"aiWaitMs":99999999999999999999,"voucherWaitMs":9223372036854775807"""),
        )
    }

    @Test
    fun `PI-07 missing wait becomes default`() {
        assertEquals(IntegrityConfig.On(42, 800, 2000), on("42", """"other":1"""))
        assertEquals(IntegrityConfig.On(42, 800, 1500), on("42", """"voucherWaitMs":1500"""))
        assertEquals(IntegrityConfig.On(42, 500, 2000), on("42", """"aiWaitMs":500"""))
    }

    @Test
    fun `PI-07 non integer wait becomes default`() {
        assertEquals(IntegrityConfig.On(42, 800, 2000), on("42", """"aiWaitMs":"abc","voucherWaitMs":true"""))
        assertEquals(IntegrityConfig.On(42, 800, 2000), on("42", """"aiWaitMs":1.5,"voucherWaitMs":null"""))
        assertEquals(IntegrityConfig.On(42, 800, 2000), on("42", """"aiWaitMs":{},"voucherWaitMs":[]"""))
    }

    @Test
    fun `PI-07 a wait sent as a JSON string becomes default`() {
        assertEquals(
            IntegrityConfig.On(42, 800, 2000, 2000),
            on("42", """"aiWaitMs":"500","voucherWaitMs":"1500","purchaseWaitMs":"700""""),
        )
        assertEquals(IntegrityConfig.On(42, 800, 2000, 2000), on("42", """"aiWaitMs":"800","voucherWaitMs":"2000""""))
    }

    @Test
    fun `PI-07 purchaseWaitMs missing becomes 2000`() {
        val config = on("42", """"aiWaitMs":500,"voucherWaitMs":1500""") as IntegrityConfig.On
        assertEquals(2000L, config.purchaseWaitMs)
        assertEquals(IntegrityConfig.On(42, 500, 1500, 2000), config)
    }

    @Test
    fun `PI-07 purchaseWaitMs is parsed and clamped like the other waits`() {
        assertEquals(IntegrityConfig.On(42, 800, 2000, 1234), on("42", """"aiWaitMs":800,"voucherWaitMs":2000,"purchaseWaitMs":1234"""))
        assertEquals(IntegrityConfig.On(42, 800, 2000, 100), on("42", """"aiWaitMs":800,"voucherWaitMs":2000,"purchaseWaitMs":0"""))
        assertEquals(IntegrityConfig.On(42, 800, 2000, 100), on("42", """"aiWaitMs":800,"voucherWaitMs":2000,"purchaseWaitMs":99"""))
        assertEquals(IntegrityConfig.On(42, 800, 2000, 100), on("42", """"aiWaitMs":800,"voucherWaitMs":2000,"purchaseWaitMs":100"""))
        assertEquals(IntegrityConfig.On(42, 800, 2000, 3000), on("42", """"aiWaitMs":800,"voucherWaitMs":2000,"purchaseWaitMs":3000"""))
        assertEquals(IntegrityConfig.On(42, 800, 2000, 3000), on("42", """"aiWaitMs":800,"voucherWaitMs":2000,"purchaseWaitMs":3001"""))
        assertEquals(IntegrityConfig.On(42, 800, 2000, 3000), on("42", """"aiWaitMs":800,"voucherWaitMs":2000,"purchaseWaitMs":10000"""))
        assertEquals(IntegrityConfig.On(42, 800, 2000, 100), on("42", """"aiWaitMs":800,"voucherWaitMs":2000,"purchaseWaitMs":-1"""))
    }

    @Test
    fun `PI-07 a non integer purchaseWaitMs becomes 2000`() {
        for (value in listOf("null", "true", "1.5", "\"abc\"", "{}", "[]")) {
            assertEquals(
                "purchaseWaitMs $value",
                IntegrityConfig.On(42, 800, 2000, 2000),
                on("42", """"aiWaitMs":800,"voucherWaitMs":2000,"purchaseWaitMs":$value"""),
            )
        }
    }

    @Test
    fun `PI-07 On defaults purchaseWaitMs to 2000`() {
        assertEquals(2000L, IntegrityConfig.On(42, 800, 2000).purchaseWaitMs)
    }

    @Test
    fun `PI-07 unknown and future fields are ignored`() {
        assertEquals(
            IntegrityConfig.On(42, 800, 2000),
            on("42", """"aiWaitMs":800,"voucherWaitMs":2000,"purchaseWaitMs":2000,"newThing":{"a":1}"""),
        )
    }

    @Test
    fun `PI-07 integrity that is not an object is Off`() {
        for (bad in listOf("\"42\"", "42", "[]", "true", "{}")) {
            assertEquals("integrity $bad", IntegrityConfig.Off, IntegrityConfig.fromSummary(summary(bad)))
        }
    }

    @Test
    fun `PI-07 unreadable summary is Off`() {
        for (bad in listOf("", "not json", "[]", "null", "{")) {
            assertEquals("summary '$bad'", IntegrityConfig.Off, IntegrityConfig.fromSummary(bad))
        }
    }

    @Test
    fun `PI-13 each action uses its own wait`() {
        val config = IntegrityConfig.On(42, 250, 1750, 2750)
        assertEquals(250L, config.waitMs(IntegrityAction.AI_REQUEST))
        assertEquals(1750L, config.waitMs(IntegrityAction.VOUCHER_REDEEM))
        assertEquals(2750L, config.waitMs(IntegrityAction.PLAY_PURCHASE))
        assertEquals(2000L, IntegrityConfig.On(42, 250, 1750).waitMs(IntegrityAction.PLAY_PURCHASE))
    }

    @Test
    fun `PI-03 action wire values`() {
        assertEquals("ai_request", IntegrityAction.AI_REQUEST.wire)
        assertEquals("voucher_redeem", IntegrityAction.VOUCHER_REDEEM.wire)
        assertEquals("play_purchase", IntegrityAction.PLAY_PURCHASE.wire)
    }

    // ---------- PI-11 prepare policy ----------

    private val t0: Instant = Instant.parse("2026-12-21T10:00:00Z")
    private val today: LocalDate = LocalDate.of(2026, 12, 21)

    private fun decide(now: Instant, state: IntegrityPrepareState) = IntegrityPreparePolicy.decide(now, state)

    @Test
    fun `PI-11 rule 1 a prepare in flight waits`() {
        val state = IntegrityPrepareState(prepareInFlight = true)
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0, state))
        val stale = IntegrityPrepareState(
            providerHeld = true, prepareInFlight = true, lastAttemptAt = t0.minus(Duration.ofDays(1)),
            attemptsToday = 1, attemptsDay = today, providerPreparedAt = t0.minus(Duration.ofDays(1)),
        )
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0, stale))
    }

    @Test
    fun `PI-11 rule 2 ten attempts this IST day waits and nine prepares`() {
        val ten = IntegrityPrepareState(lastAttemptAt = t0.minusSeconds(3600), attemptsToday = 10, attemptsDay = today)
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0, ten))
        val nine = ten.copy(attemptsToday = 9)
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t0, nine))
    }

    @Test
    fun `PI-11 rule 2 day count resets at midnight IST not at the food day`() {
        // 2026-12-21T18:30:00Z is 00:00 IST on 22 December.
        val lastAttempt = Instant.parse("2026-12-21T18:00:00Z")
        val capped = IntegrityPrepareState(lastAttemptAt = lastAttempt, attemptsToday = 10, attemptsDay = today)
        assertEquals(IntegrityPrepareDecision.Wait, decide(Instant.parse("2026-12-21T18:29:59Z"), capped))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(Instant.parse("2026-12-21T18:30:00Z"), capped))
        // 03:59 IST, while the day before's chat is still open; the calendar day has already reset.
        assertEquals(IntegrityPrepareDecision.Prepare, decide(Instant.parse("2026-12-21T22:29:00Z"), capped))
    }

    @Test
    fun `PI-11 istDay uses the IST calendar day`() {
        assertEquals(today, IntegrityPreparePolicy.istDay(Instant.parse("2026-12-21T18:29:59.999Z")))
        assertEquals(LocalDate.of(2026, 12, 22), IntegrityPreparePolicy.istDay(Instant.parse("2026-12-21T18:30:00Z")))
        assertEquals(today, IntegrityPreparePolicy.istDay(Instant.parse("2026-12-20T18:30:00Z")))
    }

    @Test
    fun `PI-11 started counts attempts and resets the count on a new IST day`() {
        var state = IntegrityPrepareState()
        var now = Instant.parse("2026-12-21T05:00:00Z")
        repeat(10) {
            assertEquals("attempt ${it + 1}", IntegrityPrepareDecision.Prepare, decide(now, state))
            state = state.started(now).failed("CLOUD_PROJECT_NUMBER_IS_INVALID").configurationChanged()
            now = now.plusSeconds(120)
        }
        assertEquals(10, state.attemptsToday)
        assertEquals(IntegrityPrepareDecision.Wait, decide(now, state))
        val nextDay = Instant.parse("2026-12-21T18:31:00Z")
        assertEquals(IntegrityPrepareDecision.Prepare, decide(nextDay, state))
        val after = state.started(nextDay)
        assertEquals(1, after.attemptsToday)
        assertEquals(LocalDate.of(2026, 12, 22), after.attemptsDay)
        assertTrue(after.prepareInFlight)
        assertEquals(nextDay, after.lastAttemptAt)
    }

    @Test
    fun `PI-11 rule 3 first transient failure retries after 5 seconds`() {
        val failed = IntegrityPrepareState().started(t0).failed("NETWORK_ERROR")
        assertEquals(1, failed.consecutiveTransientFailures)
        assertFalse(failed.prepareInFlight)
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0.plusMillis(4_999), failed))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t0.plusSeconds(5), failed))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t0.plusSeconds(30), failed))
    }

    @Test
    fun `PI-11 rule 3 second transient failure retries after 10 seconds`() {
        val t1 = t0.plusSeconds(5)
        val twice = IntegrityPrepareState().started(t0).failed("TOO_MANY_REQUESTS")
            .started(t1).failed("GOOGLE_SERVER_UNAVAILABLE")
        assertEquals(2, twice.consecutiveTransientFailures)
        assertEquals(IntegrityPrepareDecision.Wait, decide(t1.plusMillis(9_999), twice))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t1.plusSeconds(10), twice))
    }

    @Test
    fun `PI-11 rule 3 third transient failure retries after exactly 20 seconds`() {
        val t1 = t0.plusSeconds(5)
        val t2 = t1.plusSeconds(10)
        val thrice = IntegrityPrepareState().started(t0).failed("NETWORK_ERROR")
            .started(t1).failed("CLIENT_TRANSIENT_ERROR")
            .started(t2).failed("INTERNAL_ERROR")
        assertEquals(3, thrice.consecutiveTransientFailures)
        assertFalse(thrice.nonRetryableFailure)
        assertEquals(IntegrityPrepareDecision.Wait, decide(t2.plusSeconds(10), thrice))
        assertEquals(IntegrityPrepareDecision.Wait, decide(t2.plusMillis(19_999), thrice))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t2.plusSeconds(20), thrice))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t2.plusSeconds(45), thrice))
    }

    @Test
    fun `PI-11 rule 3 the whole 5 10 20 schedule counts from each last attempt`() {
        var state = IntegrityPrepareState()
        var at = t0
        val codes = listOf("NETWORK_ERROR", "TOO_MANY_REQUESTS", "GOOGLE_SERVER_UNAVAILABLE")
        for ((index, step) in listOf(5L, 10L, 20L).withIndex()) {
            state = state.started(at).failed(codes[index])
            assertEquals("failure ${index + 1}", index + 1, state.consecutiveTransientFailures)
            assertEquals("failure ${index + 1} just before", IntegrityPrepareDecision.Wait, decide(at.plusSeconds(step).minusMillis(1), state))
            assertEquals("failure ${index + 1} at the step", IntegrityPrepareDecision.Prepare, decide(at.plusSeconds(step), state))
            at = at.plusSeconds(step)
        }
    }

    @Test
    fun `PI-11 rule 3 after the fourth transient failure waits at any later time`() {
        var state = IntegrityPrepareState()
        var at = t0
        for ((code, step) in listOf("NETWORK_ERROR" to 5L, "CLIENT_TRANSIENT_ERROR" to 10L, "INTERNAL_ERROR" to 20L, "NETWORK_ERROR" to 0L)) {
            state = state.started(at).failed(code)
            at = at.plusSeconds(step)
        }
        assertEquals(4, state.consecutiveTransientFailures)
        assertEquals(4, state.attemptsToday)
        for (later in listOf(Duration.ofSeconds(5), Duration.ofSeconds(20), Duration.ofSeconds(40), Duration.ofSeconds(60),
            Duration.ofMinutes(10), Duration.ofHours(5))) {
            assertEquals("after $later", IntegrityPrepareDecision.Wait, decide(at.plus(later), state))
        }
        // The next IST day resets the attempt count, not the transient stop.
        assertEquals(IntegrityPrepareDecision.Wait, decide(Instant.parse("2026-12-22T05:00:00Z"), state))
        assertEquals(IntegrityPrepareDecision.Wait, decide(Instant.parse("2026-12-25T05:00:00Z"), state))
    }

    @Test
    fun `PI-11 rule 3 four consecutive transient failures wait until the configuration changes`() {
        var state = IntegrityPrepareState()
        var now = t0
        for (code in listOf("NETWORK_ERROR", "CLIENT_TRANSIENT_ERROR", "INTERNAL_ERROR", "NETWORK_ERROR")) {
            state = state.started(now).failed(code)
            now = now.plusSeconds(30)
        }
        assertEquals(IntegrityPrepareDecision.Wait, decide(now.plus(Duration.ofHours(5)), state))
        val changed = state.configurationChanged()
        assertEquals(0, changed.consecutiveTransientFailures)
        assertEquals(IntegrityPrepareDecision.Prepare, decide(now.plus(Duration.ofHours(5)), changed))
    }

    @Test
    fun `PI-11 rule 3 a failed refresh retries after 5 seconds with the older provider in use`() {
        val old = IntegrityPrepareState(
            providerHeld = true, lastAttemptAt = t0.minus(Duration.ofHours(7)), attemptsToday = 1, attemptsDay = today,
            providerPreparedAt = t0.minus(Duration.ofHours(7)),
        )
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t0, old))
        val failedRefresh = old.started(t0).failed("NETWORK_ERROR")
        assertTrue("older provider still held", failedRefresh.providerHeld)
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0.plusMillis(4_999), failedRefresh))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t0.plusSeconds(5), failedRefresh))
    }

    @Test
    fun `PI-11 rule 3 a success ends the run so the next transient failure waits 5 seconds`() {
        // A success between failures resets the run of transient failures.
        val state = IntegrityPrepareState().started(t0).failed("NETWORK_ERROR")
            .started(t0.plusSeconds(5)).failed("NETWORK_ERROR")
            .started(t0.plusSeconds(15)).succeeded(t0.plusSeconds(16))
            .started(t0.plus(Duration.ofHours(6))).failed("NETWORK_ERROR")
        assertEquals(1, state.consecutiveTransientFailures)
        val at = t0.plus(Duration.ofHours(6))
        assertEquals(IntegrityPrepareDecision.Wait, decide(at.plusMillis(4_999), state))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(at.plusSeconds(5), state))
    }

    @Test
    fun `PI-10 a configuration change clears failures and the last attempt but keeps the IST day count`() {
        val failed = IntegrityPrepareState().started(t0).failed("NETWORK_ERROR")
            .started(t0.plusSeconds(5)).failed("CLOUD_PROJECT_NUMBER_IS_INVALID")
        assertEquals(2, failed.attemptsToday)
        val changed = failed.configurationChanged()
        assertEquals(0, changed.consecutiveTransientFailures)
        assertFalse(changed.nonRetryableFailure)
        assertNull(changed.lastAttemptAt)
        assertEquals(2, changed.attemptsToday)
        assertEquals(today, changed.attemptsDay)
        // Allowed at once, although less than 60 seconds have passed since the last attempt.
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t0.plusSeconds(6), changed))
        // The kept day count still caps prepares.
        val capped = IntegrityPrepareState(lastAttemptAt = t0.minusSeconds(10), attemptsToday = 10, attemptsDay = today)
            .configurationChanged()
        assertEquals(10, capped.attemptsToday)
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0, capped))
    }

    @Test
    fun `PI-11 a success resets the transient count`() {
        val state = IntegrityPrepareState().started(t0).failed("NETWORK_ERROR")
            .started(t0.plusSeconds(5)).succeeded(t0.plusSeconds(6))
        assertEquals(0, state.consecutiveTransientFailures)
        assertTrue(state.providerHeld)
        assertFalse(state.prepareInFlight)
        assertEquals(t0.plusSeconds(6), state.providerPreparedAt)
    }

    @Test
    fun `PI-11 rule 4 a non retryable failure waits until the configuration changes`() {
        for (code in listOf("CLOUD_PROJECT_NUMBER_IS_INVALID", "API_NOT_AVAILABLE", "PLAY_STORE_NOT_FOUND", "UNKNOWN", null)) {
            val failed = IntegrityPrepareState().started(t0).failed(code)
            assertTrue("$code is non-retryable", failed.nonRetryableFailure)
            assertEquals("$code", IntegrityPrepareDecision.Wait, decide(t0.plus(Duration.ofHours(20)), failed))
            val changed = failed.configurationChanged()
            assertFalse(changed.nonRetryableFailure)
            assertEquals("$code", IntegrityPrepareDecision.Prepare, decide(t0.plus(Duration.ofHours(20)), changed))
        }
    }

    @Test
    fun `PI-11 rule 5 no provider prepares at once and then only 60 seconds after an attempt`() {
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t0, IntegrityPrepareState()))
        val dropped = IntegrityPrepareState().started(t0).succeeded(t0.plusSeconds(1)).providerDropped()
        assertFalse(dropped.providerHeld)
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0.plusMillis(59_999), dropped))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t0.plusSeconds(60), dropped))
    }

    @Test
    fun `PI-11 rule 6 a provider 6 hours old is refreshed`() {
        val held = IntegrityPrepareState().started(t0).succeeded(t0)
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0.plus(Duration.ofHours(6)).minusMillis(1), held))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t0.plus(Duration.ofHours(6)), held))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t0.plus(Duration.ofDays(3)), held))
    }

    @Test
    fun `PI-11 rule 6 refresh also needs 60 seconds since the last attempt`() {
        val old = IntegrityPrepareState(
            providerHeld = true, lastAttemptAt = t0.minusSeconds(30), attemptsToday = 1, attemptsDay = today,
            providerPreparedAt = t0.minus(Duration.ofHours(7)),
        )
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0, old))
        assertEquals(IntegrityPrepareDecision.Prepare, decide(t0.plusSeconds(30), old))
    }

    @Test
    fun `PI-11 rule 7 a fresh provider waits`() {
        val held = IntegrityPrepareState().started(t0).succeeded(t0.plusSeconds(1))
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0.plus(Duration.ofHours(1)), held))
    }

    @Test
    fun `PI-11 rule order daily cap before transient backoff and non retryable before refresh`() {
        val cappedTransient = IntegrityPrepareState(
            lastAttemptAt = t0.minusSeconds(3600), attemptsToday = 10, attemptsDay = today,
            consecutiveTransientFailures = 1,
        )
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0, cappedTransient))
        val staleButBroken = IntegrityPrepareState(
            providerHeld = true, lastAttemptAt = t0.minus(Duration.ofHours(7)), attemptsToday = 1,
            attemptsDay = today, nonRetryableFailure = true, providerPreparedAt = t0.minus(Duration.ofHours(7)),
        )
        assertEquals(IntegrityPrepareDecision.Wait, decide(t0, staleButBroken))
    }

    // ---------- PI-12 request hash ----------

    private fun sha(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    @Test
    fun `PI-12 spec vectors`() {
        assertEquals(
            "d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10",
            IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f"),
        )
        assertEquals(
            "84899424662fb0a6e515dd200308472578e47a82a3863cbb97d060799699fcf1",
            IntegrityRequestHash.compute(IntegrityAction.VOUCHER_REDEEM, "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f"),
        )
        assertEquals(
            "fc8e732bc9c09f7634e0be29d522ee9ec197b9e4c1238c3319c3a15cecebe1c2",
            IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, "00000000-0000-4000-8000-000000000001"),
        )
    }

    @Test
    fun `PI-12 upper case uuid gives the same hash`() {
        assertEquals(
            "d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10",
            IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, "3F2B8C1E-5D4A-4E7B-9C0D-1A2B3C4D5E6F"),
        )
        assertEquals(
            IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f"),
            IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, "3f2B8c1E-5d4A-4e7B-9c0D-1a2B3c4D5e6F"),
        )
    }

    @Test
    fun `PI-12 spec vectors match an independent SHA-256 of the stated input`() {
        assertEquals(
            sha("ahaarly-integrity-v1|ai_request|3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f"),
            "d32627342b5f46628d7fb392b54f4713605229c37bce9daf5dc5916a94f1bb10",
        )
        val id = "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d"
        assertEquals(
            sha("ahaarly-integrity-v1|voucher_redeem|$id"),
            IntegrityRequestHash.compute(IntegrityAction.VOUCHER_REDEEM, id),
        )
    }

    @Test
    fun `PI-12 not a uuid gives null`() {
        for (bad in listOf("not-a-uuid", "", "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6", "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f0",
            "zf2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f", "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f|x")) {
            assertNull("requestId '$bad'", IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, bad))
        }
        assertNull(IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, null))
    }

    @Test
    fun `PI-12 only the 36 character hyphenated form is a uuid`() {
        val notUuids = listOf(
            "{3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f}",
            "3f2b8c1e5d4a4e7b9c0d1a2b3c4d5e6f",
            " 3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f",
            "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f ",
            "urn:uuid:3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f",
            "(3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f)",
            "3f2b8c1e-5d4a4e7b-9c0d-1a2b3c4d5e6f",
            "3f2b8c1e5-d4a-4e7b-9c0d-1a2b3c4d5e6f",
            "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f\n",
            "3f2b8c1e_5d4a_4e7b_9c0d_1a2b3c4d5e6f",
            "３f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f",
        )
        for (action in listOf(IntegrityAction.AI_REQUEST, IntegrityAction.VOUCHER_REDEEM)) {
            for (bad in notUuids) {
                assertNull("$action '$bad'", IntegrityRequestHash.compute(action, bad))
            }
        }
    }

    @Test
    fun `PI-12 version and variant digits are not checked`() {
        val id = "3f2b8c1e-5d4a-0e7b-0c0d-1a2b3c4d5e6f"
        assertEquals(sha("ahaarly-integrity-v1|ai_request|$id"), IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, id))
        val nil = "00000000-0000-0000-0000-000000000000"
        assertEquals(sha("ahaarly-integrity-v1|ai_request|$nil"), IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, nil))
        val max = "FFFFFFFF-FFFF-FFFF-FFFF-FFFFFFFFFFFF"
        assertEquals(
            sha("ahaarly-integrity-v1|voucher_redeem|${max.lowercase()}"),
            IntegrityRequestHash.compute(IntegrityAction.VOUCHER_REDEEM, max),
        )
    }

    @Test
    fun `PI-12 hash is 64 lowercase hex and holds no part of the request id`() {
        val id = "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f"
        for (action in listOf(IntegrityAction.AI_REQUEST, IntegrityAction.VOUCHER_REDEEM)) {
            val hash = IntegrityRequestHash.compute(action, id)!!
            assertTrue(Regex("[0-9a-f]{64}").matches(hash))
            assertFalse(hash.contains("3f2b8c1e"))
        }
        assertNotEquals(
            IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, id),
            IntegrityRequestHash.compute(IntegrityAction.VOUCHER_REDEEM, id),
        )
    }

    // ---------- PI-13 error codes ----------

    @Test
    fun `PI-13 normalise keeps valid names and maps anything else to UNKNOWN`() {
        for (good in listOf("NETWORK_ERROR", "TIMEOUT", "PROVIDER_NOT_READY", "A", "_", "9", "X".repeat(64))) {
            assertEquals(good, IntegrityErrorCode.normalise(good))
        }
        for (bad in listOf(null, "", "network_error", "Network_Error", "X".repeat(65), "A-B", "ERR 1", "ERR\n", "\nERR",
            "ÉRROR", "ERR١", "ERR\u0000")) {
            assertEquals("raw '$bad'", "UNKNOWN", IntegrityErrorCode.normalise(bad))
        }
    }

    @Test
    fun `PI-13 transient prepare errors`() {
        for (name in listOf("NETWORK_ERROR", "TOO_MANY_REQUESTS", "GOOGLE_SERVER_UNAVAILABLE", "CLIENT_TRANSIENT_ERROR", "INTERNAL_ERROR")) {
            assertTrue(name, IntegrityErrorCode.isTransient(name))
        }
        for (name in listOf("INTEGRITY_TOKEN_PROVIDER_INVALID", "API_NOT_AVAILABLE", "PLAY_STORE_NOT_FOUND",
            "PLAY_SERVICES_NOT_FOUND", "PLAY_STORE_VERSION_OUTDATED", "PLAY_SERVICES_VERSION_OUTDATED",
            "CLOUD_PROJECT_NUMBER_IS_INVALID", "APP_NOT_INSTALLED", "APP_UID_MISMATCH", "CANNOT_BIND_TO_SERVICE",
            "REQUEST_HASH_TOO_LONG", "UNKNOWN", "network_error", "", "TIMEOUT")) {
            assertFalse(name, IntegrityErrorCode.isTransient(name))
        }
    }

    @Test
    fun `PI-13 Play standard error code numbers map to their official names`() {
        // StandardIntegrityErrorCode constants, developer.android.com reference, read 2026-12-21.
        val official = mapOf(
            -1 to "API_NOT_AVAILABLE", -2 to "PLAY_STORE_NOT_FOUND", -3 to "NETWORK_ERROR",
            -5 to "APP_NOT_INSTALLED", -6 to "PLAY_SERVICES_NOT_FOUND", -7 to "APP_UID_MISMATCH",
            -8 to "TOO_MANY_REQUESTS", -9 to "CANNOT_BIND_TO_SERVICE", -12 to "GOOGLE_SERVER_UNAVAILABLE",
            -14 to "PLAY_STORE_VERSION_OUTDATED", -15 to "PLAY_SERVICES_VERSION_OUTDATED",
            -16 to "CLOUD_PROJECT_NUMBER_IS_INVALID", -17 to "REQUEST_HASH_TOO_LONG",
            -18 to "CLIENT_TRANSIENT_ERROR", -19 to "INTEGRITY_TOKEN_PROVIDER_INVALID", -100 to "INTERNAL_ERROR",
        )
        for ((code, name) in official) assertEquals("code $code", name, IntegrityErrorCode.nameOf(code))
        for (unknown in listOf(-4, -10, -99, -101, 1, 999)) assertNull("code $unknown", IntegrityErrorCode.nameOf(unknown))
    }

    // ---------- PI-14 headers ----------

    @Test
    fun `PI-14 token result gives token and ms only`() {
        val headers = IntegrityHeaders.of(IntegrityResult.Token("abc.DEF-_=+/09"), 250)
        assertEquals(mapOf("Ahaarly-Integrity-Token" to "abc.DEF-_=+/09", "Ahaarly-Integrity-Ms" to "250"), headers)
    }

    @Test
    fun `PI-14 error result gives normalised error and ms only`() {
        assertEquals(
            mapOf("Ahaarly-Integrity-Error" to "TIMEOUT", "Ahaarly-Integrity-Ms" to "800"),
            IntegrityHeaders.of(IntegrityResult.Error("TIMEOUT"), 800),
        )
        assertEquals(
            mapOf("Ahaarly-Integrity-Error" to "UNKNOWN", "Ahaarly-Integrity-Ms" to "5"),
            IntegrityHeaders.of(IntegrityResult.Error("bad code!"), 5),
        )
        assertEquals("UNKNOWN", IntegrityHeaders.of(IntegrityResult.Error(""), 5)["Ahaarly-Integrity-Error"])
    }

    @Test
    fun `PI-14 Off gives no headers`() {
        assertEquals(emptyMap<String, String>(), IntegrityHeaders.of(IntegrityResult.Off, 0))
        assertEquals(emptyMap<String, String>(), IntegrityHeaders.of(IntegrityResult.Off, 500))
    }

    @Test
    fun `PI-14 waited ms is clamped to 0 to 60000`() {
        val token = IntegrityResult.Token("t")
        assertEquals("0", IntegrityHeaders.of(token, -1)["Ahaarly-Integrity-Ms"])
        assertEquals("0", IntegrityHeaders.of(token, Long.MIN_VALUE)["Ahaarly-Integrity-Ms"])
        assertEquals("0", IntegrityHeaders.of(token, 0)["Ahaarly-Integrity-Ms"])
        assertEquals("60000", IntegrityHeaders.of(token, 60_000)["Ahaarly-Integrity-Ms"])
        assertEquals("60000", IntegrityHeaders.of(token, 60_001)["Ahaarly-Integrity-Ms"])
        assertEquals("60000", IntegrityHeaders.of(IntegrityResult.Error("TIMEOUT"), Long.MAX_VALUE)["Ahaarly-Integrity-Ms"])
    }

    @Test
    fun `PI-15 a token result does not print its value`() {
        val secret = "eyJhbGciOiJBMjU2S1ciLCJlbmMiOiJBMjU2R0NNIn0.secret-token-value"
        assertFalse(IntegrityResult.Token(secret).toString().contains("secret-token-value"))
    }

    // ---------- PI-10, PI-13 orchestration with fakes ----------

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        scope.cancel()
    }

    private class FakeProvider(
        @Volatile var delayMs: Long = 0,
        @Volatile var token: String = "token.abc-_=+/",
        @Volatile var error: Throwable? = null,
    ) : IntegrityTokenProvider {
        val hashes = CopyOnWriteArrayList<String>()
        override suspend fun request(requestHash: String): String {
            hashes += requestHash
            delay(delayMs)
            error?.let { throw it }
            return token
        }
    }

    private class FakeSource(
        @Volatile var provider: FakeProvider = FakeProvider(),
        @Volatile var prepareDelayMs: Long = 0,
    ) : IntegrityProviderSource {
        val prepares = AtomicInteger()
        val projects = CopyOnWriteArrayList<Long>()
        val threads = CopyOnWriteArrayList<Thread>()
        val errors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        override suspend fun prepare(cloudProjectNumber: Long): IntegrityTokenProvider {
            prepares.incrementAndGet()
            projects += cloudProjectNumber
            threads += Thread.currentThread()
            delay(prepareDelayMs)
            errors.poll()?.let { throw it }
            return provider
        }
    }

    private val now = AtomicReference(Instant.parse("2026-12-21T06:00:00Z"))
    private fun advance(seconds: Long) {
        now.updateAndGet { it.plusSeconds(seconds) }
    }

    private fun tokens(source: FakeSource) = IntegrityTokens(source, scope, clock = { now.get() })

    private fun awaitUntil(timeoutMs: Long = 2_000, condition: () -> Boolean) {
        val end = System.nanoTime() + timeoutMs * 1_000_000
        while (!condition() && System.nanoTime() < end) Thread.sleep(5)
    }

    private fun settle() = Thread.sleep(150)

    private val uuid = "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f"
    private val config = IntegrityConfig.On(cloudProjectNumber = 987654321098L, aiWaitMs = 300, voucherWaitMs = 900)

    private fun ready(source: FakeSource, cfg: IntegrityConfig = config): IntegrityTokens {
        val gate = tokens(source)
        gate.configure(cfg)
        gate.maybePrepare()
        awaitUntil { source.prepares.get() >= 1 }
        settle()
        return gate
    }

    private class Timed(val headers: Map<String, String>, val elapsedMs: Long)

    private fun run(gate: IntegrityGate, action: IntegrityAction, requestId: String? = uuid): Timed = runBlocking {
        val start = System.nanoTime()
        val attempt = gate.begin(action, requestId)
        val headers = attempt.headers()
        Timed(headers, (System.nanoTime() - start) / 1_000_000)
    }

    private fun warmUp() {
        val source = FakeSource()
        val gate = ready(source)
        repeat(3) { run(gate, IntegrityAction.AI_REQUEST) }
    }

    private fun assertOneOf(headers: Map<String, String>) {
        val hasToken = headers.containsKey("Ahaarly-Integrity-Token")
        val hasError = headers.containsKey("Ahaarly-Integrity-Error")
        assertTrue("exactly one of token and error: $headers", hasToken != hasError)
        val ms = headers["Ahaarly-Integrity-Ms"]?.toLongOrNull()
        assertTrue("ms present and in range: $headers", ms != null && ms in 0..60_000)
    }

    @Test
    fun `PI-10 an On configuration prepares once in the background with the project number`() {
        val source = FakeSource()
        val gate = tokens(source)
        gate.configure(config)
        awaitUntil { source.prepares.get() >= 1 }
        settle()
        assertEquals(1, source.prepares.get())
        assertEquals(listOf(987654321098L), source.projects.toList())
        assertTrue(gate.enabled)
    }

    @Test
    fun `PI-10 configuring the same On twice does not prepare twice`() {
        val source = FakeSource()
        val gate = tokens(source)
        gate.configure(config)
        gate.maybePrepare()
        awaitUntil { source.prepares.get() >= 1 }
        gate.configure(config)
        gate.maybePrepare()
        settle()
        assertEquals(1, source.prepares.get())
    }

    @Test
    fun `PI-10 an Off configuration never prepares and sends no headers`() {
        val source = FakeSource()
        val gate = tokens(source)
        gate.configure(IntegrityConfig.Off)
        gate.maybePrepare()
        settle()
        assertEquals(0, source.prepares.get())
        assertFalse(gate.enabled)
        assertEquals(emptyMap<String, String>(), run(gate, IntegrityAction.AI_REQUEST).headers)
        assertEquals(emptyMap<String, String>(), run(gate, IntegrityAction.VOUCHER_REDEEM).headers)
        assertTrue(source.provider.hashes.isEmpty())
    }

    @Test
    fun `PI-06 with no summary ever loaded no token is requested`() {
        val source = FakeSource()
        val gate = tokens(source)
        gate.maybePrepare()
        settle()
        assertEquals(0, source.prepares.get())
        assertEquals(emptyMap<String, String>(), run(gate, IntegrityAction.AI_REQUEST).headers)
    }

    @Test
    fun `PI-10 turning Off drops the provider and stops requesting tokens`() {
        val source = FakeSource()
        val gate = ready(source)
        assertTrue(run(gate, IntegrityAction.AI_REQUEST).headers.containsKey("Ahaarly-Integrity-Token"))
        gate.configure(IntegrityConfig.Off)
        assertFalse(gate.enabled)
        val before = source.provider.hashes.size
        assertEquals(emptyMap<String, String>(), run(gate, IntegrityAction.AI_REQUEST).headers)
        assertEquals(before, source.provider.hashes.size)
        gate.configure(config)
        gate.maybePrepare()
        awaitUntil { source.prepares.get() >= 2 }
        assertEquals(2, source.prepares.get())
    }

    @Test
    fun `PI-10 preparing does not block the caller or run on its thread`() {
        val source = FakeSource(prepareDelayMs = 1_000)
        val gate = tokens(source)
        val start = System.nanoTime()
        gate.configure(config)
        gate.maybePrepare()
        val tookMs = (System.nanoTime() - start) / 1_000_000
        assertTrue("configure returned after $tookMs ms", tookMs < 200)
        awaitUntil { source.prepares.get() >= 1 }
        assertFalse(source.threads.any { it == Thread.currentThread() })
    }

    @Test
    fun `PI-13 a token in time is sent with the waited ms and the PI-12 hash`() {
        warmUp()
        val source = FakeSource(provider = FakeProvider(delayMs = 50, token = "tok.EN-_=+/0"))
        val gate = ready(source)
        val result = run(gate, IntegrityAction.AI_REQUEST)
        assertOneOf(result.headers)
        assertEquals("tok.EN-_=+/0", result.headers["Ahaarly-Integrity-Token"])
        val ms = result.headers["Ahaarly-Integrity-Ms"]!!.toLong()
        assertTrue("waited $ms ms", ms in 40..300)
        assertTrue("proceeded after ${result.elapsedMs} ms", result.elapsedMs < 250)
        assertEquals(listOf(IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, uuid)), source.provider.hashes.toList())
    }

    @Test
    fun `PI-13 voucher redemption uses the voucher hash and wait`() {
        warmUp()
        val source = FakeSource(provider = FakeProvider(delayMs = 500))
        val gate = ready(source)
        val ai = run(gate, IntegrityAction.AI_REQUEST)
        assertEquals("TIMEOUT", ai.headers["Ahaarly-Integrity-Error"])
        val voucher = run(gate, IntegrityAction.VOUCHER_REDEEM)
        assertEquals("token.abc-_=+/", voucher.headers["Ahaarly-Integrity-Token"])
        assertEquals(IntegrityRequestHash.compute(IntegrityAction.VOUCHER_REDEEM, uuid), source.provider.hashes.last())
    }

    @Test
    fun `PI-13 a token after the budget sends TIMEOUT no later than budget plus 50 ms`() {
        warmUp()
        val source = FakeSource(provider = FakeProvider(delayMs = 2_000))
        val gate = ready(source)
        val result = run(gate, IntegrityAction.AI_REQUEST)
        assertOneOf(result.headers)
        assertEquals("TIMEOUT", result.headers["Ahaarly-Integrity-Error"])
        assertFalse(result.headers.containsKey("Ahaarly-Integrity-Token"))
        assertTrue("proceeded after ${result.elapsedMs} ms", result.elapsedMs in 290..350)
        val ms = result.headers["Ahaarly-Integrity-Ms"]!!.toLong()
        assertTrue("waited $ms ms", ms in 290..350)
    }

    @Test
    fun `PI-13 a failing token request proceeds at once with the Play error code and is not retried`() {
        warmUp()
        val provider = FakeProvider(error = IntegrityException("NETWORK_ERROR"))
        val source = FakeSource(provider = provider)
        val gate = ready(source)
        val result = run(gate, IntegrityAction.VOUCHER_REDEEM)
        assertOneOf(result.headers)
        assertEquals("NETWORK_ERROR", result.headers["Ahaarly-Integrity-Error"])
        assertTrue("proceeded after ${result.elapsedMs} ms", result.elapsedMs < 100)
        settle()
        assertEquals(1, provider.hashes.size)
    }

    @Test
    fun `PI-13 unexpected failures and odd codes are sent as UNKNOWN`() {
        val provider = FakeProvider()
        val source = FakeSource(provider = provider)
        val gate = ready(source)
        for (failure in listOf<Throwable>(IntegrityException(null), IntegrityException("bad code!"), IllegalStateException("x"))) {
            provider.error = failure
            val result = run(gate, IntegrityAction.AI_REQUEST)
            assertOneOf(result.headers)
            assertEquals("$failure", "UNKNOWN", result.headers["Ahaarly-Integrity-Error"])
        }
    }

    @Test
    fun `PI-13 the wait covers a prepare in flight`() {
        warmUp()
        val quick = FakeSource(prepareDelayMs = 150)
        val gate = tokens(quick)
        gate.configure(config.copy(voucherWaitMs = 900))
        gate.maybePrepare()
        val result = run(gate, IntegrityAction.VOUCHER_REDEEM)
        assertEquals("token.abc-_=+/", result.headers["Ahaarly-Integrity-Token"])
        assertEquals(1, quick.prepares.get())

        val slow = FakeSource(prepareDelayMs = 3_000)
        val slowGate = tokens(slow)
        slowGate.configure(config)
        slowGate.maybePrepare()
        val timedOut = run(slowGate, IntegrityAction.AI_REQUEST)
        assertEquals("TIMEOUT", timedOut.headers["Ahaarly-Integrity-Error"])
        assertTrue("proceeded after ${timedOut.elapsedMs} ms", timedOut.elapsedMs in 290..350)
    }

    @Test
    fun `PI-13 no provider and none being prepared sends PROVIDER_NOT_READY at once`() {
        warmUp()
        val source = FakeSource()
        source.errors += IntegrityException("CLOUD_PROJECT_NUMBER_IS_INVALID")
        val gate = ready(source)
        val result = run(gate, IntegrityAction.AI_REQUEST)
        assertOneOf(result.headers)
        assertEquals("PROVIDER_NOT_READY", result.headers["Ahaarly-Integrity-Error"])
        assertTrue("proceeded after ${result.elapsedMs} ms", result.elapsedMs < 100)
        advance(3_600)
        gate.maybePrepare()
        settle()
        assertEquals("non-retryable prepare failure is not retried", 1, source.prepares.get())
    }

    @Test
    fun `PI-11 a non retryable prepare failure is retried after the configuration changes`() {
        val source = FakeSource()
        source.errors += IntegrityException("CLOUD_PROJECT_NUMBER_IS_INVALID")
        val gate = ready(source)
        assertEquals(1, source.prepares.get())
        gate.configure(config.copy(cloudProjectNumber = 111L))
        gate.maybePrepare()
        awaitUntil { source.prepares.get() >= 2 }
        assertEquals(2, source.prepares.get())
        assertEquals(111L, source.projects.last())
    }

    @Test
    fun `PI-11 a transient prepare failure is retried after 5 seconds`() {
        val source = FakeSource()
        source.errors += IntegrityException("NETWORK_ERROR")
        val gate = ready(source)
        assertEquals(1, source.prepares.get())
        advance(4)
        gate.maybePrepare()
        settle()
        assertEquals(1, source.prepares.get())
        advance(1)
        gate.maybePrepare()
        awaitUntil { source.prepares.get() >= 2 }
        assertEquals(2, source.prepares.get())
    }

    @Test
    fun `PI-13 INTEGRITY_TOKEN_PROVIDER_INVALID drops the provider and a new one is prepared`() {
        val provider = FakeProvider(error = IntegrityException("INTEGRITY_TOKEN_PROVIDER_INVALID"))
        val source = FakeSource(provider = provider)
        val gate = ready(source)
        val result = run(gate, IntegrityAction.AI_REQUEST)
        assertEquals("INTEGRITY_TOKEN_PROVIDER_INVALID", result.headers["Ahaarly-Integrity-Error"])
        settle()
        provider.error = null
        advance(61)
        gate.maybePrepare()
        awaitUntil { source.prepares.get() >= 2 }
        assertEquals(2, source.prepares.get())
        settle()
        assertTrue(run(gate, IntegrityAction.AI_REQUEST).headers.containsKey("Ahaarly-Integrity-Token"))
    }

    @Test
    fun `PI-11 a provider 6 hours old is refreshed and still used meanwhile`() {
        val source = FakeSource()
        val gate = ready(source)
        advance(6 * 3_600)
        source.prepareDelayMs = 1_000
        gate.maybePrepare()
        awaitUntil { source.prepares.get() >= 2 }
        assertEquals(2, source.prepares.get())
        val result = run(gate, IntegrityAction.AI_REQUEST)
        assertTrue("old provider still answers: ${result.headers}", result.headers.containsKey("Ahaarly-Integrity-Token"))
        assertTrue("did not wait for the refresh: ${result.elapsedMs} ms", result.elapsedMs < 250)
    }

    @Test
    fun `PI-13 every outcome carries exactly one of token or error and the ms header`() {
        val provider = FakeProvider()
        val source = FakeSource(provider = provider)
        val gate = ready(source)
        assertOneOf(run(gate, IntegrityAction.AI_REQUEST).headers)
        provider.delayMs = 1_000
        assertOneOf(run(gate, IntegrityAction.AI_REQUEST).headers)
        provider.delayMs = 0
        provider.error = IntegrityException("TOO_MANY_REQUESTS")
        assertOneOf(run(gate, IntegrityAction.VOUCHER_REDEEM).headers)
    }

    @Test
    fun `PI-13 the None gate and attempt add nothing`() {
        assertFalse(IntegrityGate.None.enabled)
        assertEquals(emptyMap<String, String>(), run(IntegrityGate.None, IntegrityAction.AI_REQUEST).headers)
        assertEquals(emptyMap<String, String>(), runBlocking { IntegrityAttempt.None.headers() })
    }

    // ---------- clarified rules (decisions.md 2026-12-21) ----------

    @Test
    fun `PI-13 a request id that is not a uuid sends UNKNOWN with 0 ms and requests no token`() {
        warmUp()
        val source = FakeSource()
        val gate = ready(source)
        for ((action, id) in listOf(
            IntegrityAction.AI_REQUEST to "not-a-uuid",
            IntegrityAction.AI_REQUEST to "{3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f}",
            IntegrityAction.VOUCHER_REDEEM to "3f2b8c1e5d4a4e7b9c0d1a2b3c4d5e6f",
            IntegrityAction.VOUCHER_REDEEM to null,
        )) {
            val result = run(gate, action, id)
            assertEquals("$action '$id'", "UNKNOWN", result.headers["Ahaarly-Integrity-Error"])
            assertFalse(result.headers.containsKey("Ahaarly-Integrity-Token"))
            assertTrue("proceeded after ${result.elapsedMs} ms", result.elapsedMs < 100)
        }
        settle()
        assertTrue("no token requested: ${source.provider.hashes}", source.provider.hashes.isEmpty())
    }

    @Test
    fun `PI-13 a request id that is not a uuid sends Ms 0 even when the headers are read later`() {
        val source = FakeSource()
        val gate = ready(source)
        for ((action, id) in listOf(IntegrityAction.AI_REQUEST to "not-a-uuid", IntegrityAction.VOUCHER_REDEEM to null)) {
            // No token is requested, so nothing is waited for.
            val headers = runBlocking {
                val attempt = gate.begin(action, id)
                delay(30)
                attempt.headers()
            }
            assertEquals("$action '$id' read 30 ms later", mapOf("Ahaarly-Integrity-Error" to "UNKNOWN", "Ahaarly-Integrity-Ms" to "0"), headers)
        }
    }

    @Test
    fun `PI-13 a prepare that fails during the wait reports its own Play code`() {
        warmUp()
        val source = FakeSource(prepareDelayMs = 100)
        source.errors += IntegrityException("NETWORK_ERROR")
        val gate = tokens(source)
        gate.configure(config)
        gate.maybePrepare()
        val result = run(gate, IntegrityAction.VOUCHER_REDEEM)
        assertOneOf(result.headers)
        assertEquals("NETWORK_ERROR", result.headers["Ahaarly-Integrity-Error"])
        assertTrue("proceeded after ${result.elapsedMs} ms, before the 900 ms wait", result.elapsedMs < 600)
    }

    @Test
    fun `PI-13 a prepare that fails non retryably during the wait reports its own code`() {
        warmUp()
        val source = FakeSource(prepareDelayMs = 100)
        source.errors += IntegrityException("PLAY_STORE_NOT_FOUND")
        val gate = tokens(source)
        gate.configure(config)
        gate.maybePrepare()
        val result = run(gate, IntegrityAction.VOUCHER_REDEEM)
        assertEquals("PLAY_STORE_NOT_FOUND", result.headers["Ahaarly-Integrity-Error"])
    }

    @Test
    fun `PI-10 an action start prepares when no provider is held and the wait covers it`() {
        warmUp()
        val provider = FakeProvider(error = IntegrityException("INTEGRITY_TOKEN_PROVIDER_INVALID"))
        val source = FakeSource(provider = provider)
        val gate = ready(source)
        assertEquals("INTEGRITY_TOKEN_PROVIDER_INVALID", run(gate, IntegrityAction.AI_REQUEST).headers["Ahaarly-Integrity-Error"])
        settle()
        provider.error = null
        advance(61)
        source.prepareDelayMs = 50
        val before = source.prepares.get()
        val result = run(gate, IntegrityAction.VOUCHER_REDEEM)
        assertTrue("a prepare ran at the action", source.prepares.get() > before)
        assertEquals("token.abc-_=+/", result.headers["Ahaarly-Integrity-Token"])
    }

    @Test
    fun `PI-10 a new project number prepares at once within 60 seconds of the last attempt`() {
        val source = FakeSource()
        val gate = ready(source)
        assertEquals(1, source.prepares.get())
        advance(1)
        gate.configure(config.copy(cloudProjectNumber = 555L))
        gate.maybePrepare()
        awaitUntil { source.prepares.get() >= 2 }
        assertEquals(2, source.prepares.get())
        assertEquals(listOf(987654321098L, 555L), source.projects.toList())
        settle()
        assertTrue(run(gate, IntegrityAction.AI_REQUEST).headers.containsKey("Ahaarly-Integrity-Token"))
    }

    @Test
    fun `PI-10 configuration changes keep the IST day count so the 11th prepare of the day is refused`() {
        val source = FakeSource()
        val gate = tokens(source)
        for (n in 1..11) {
            gate.configure(IntegrityConfig.On(cloudProjectNumber = n.toLong(), aiWaitMs = 300, voucherWaitMs = 900))
            gate.maybePrepare()
            if (n <= 10) awaitUntil { source.prepares.get() >= n }
            settle()
            advance(1)
        }
        assertEquals(10, source.prepares.get())
        val result = run(gate, IntegrityAction.AI_REQUEST)
        assertEquals("PROVIDER_NOT_READY", result.headers["Ahaarly-Integrity-Error"])
        // Midnight IST resets the count.
        now.set(Instant.parse("2026-12-21T18:30:00Z"))
        gate.maybePrepare()
        awaitUntil { source.prepares.get() >= 11 }
        assertEquals(11, source.prepares.get())
        assertEquals(11L, source.projects.last())
    }

    @Test
    fun `PI-10 a waits only change keeps the provider prepares nothing and uses the new waits`() {
        warmUp()
        val provider = FakeProvider(delayMs = 2_000)
        val source = FakeSource(provider = provider)
        val gate = ready(source)
        assertEquals(1, source.prepares.get())
        gate.configure(config.copy(aiWaitMs = 400))
        gate.maybePrepare()
        settle()
        assertEquals(1, source.prepares.get())
        val result = run(gate, IntegrityAction.AI_REQUEST)
        assertEquals("TIMEOUT", result.headers["Ahaarly-Integrity-Error"])
        assertTrue("new 400 ms wait used: ${result.elapsedMs} ms", result.elapsedMs in 390..450)
        assertEquals("held provider was asked", 1, provider.hashes.size)
    }

    @Test
    fun `PI-10 Off then On clears a non retryable stop and prepares at once`() {
        val source = FakeSource()
        source.errors += IntegrityException("CLOUD_PROJECT_NUMBER_IS_INVALID")
        val gate = ready(source)
        assertEquals(1, source.prepares.get())
        advance(1)
        gate.maybePrepare()
        settle()
        assertEquals(1, source.prepares.get())
        gate.configure(IntegrityConfig.Off)
        gate.configure(config)
        gate.maybePrepare()
        awaitUntil { source.prepares.get() >= 2 }
        assertEquals(2, source.prepares.get())
        assertEquals(987654321098L, source.projects.last())
    }

    @Test
    fun `PI-10 a provider 6 hours old is refreshed at the next action not before`() {
        val source = FakeSource()
        val gate = ready(source)
        advance(6 * 3_600)
        Thread.sleep(400)
        assertEquals("no background refresh", 1, source.prepares.get())
        source.prepareDelayMs = 1_000
        val result = run(gate, IntegrityAction.AI_REQUEST)
        assertTrue("old provider answers: ${result.headers}", result.headers.containsKey("Ahaarly-Integrity-Token"))
        assertTrue("did not wait for the refresh: ${result.elapsedMs} ms", result.elapsedMs < 250)
        awaitUntil { source.prepares.get() >= 2 }
        assertEquals(2, source.prepares.get())
    }

    @Test
    fun `PI-10 a transient prepare failure is retried by a timer after about 5 seconds`() {
        val source = FakeSource()
        source.errors += IntegrityException("NETWORK_ERROR")
        val gate = IntegrityTokens(source, scope) // wall clock, so the retry timer can fire
        gate.configure(config)
        awaitUntil { source.prepares.get() >= 1 }
        val firstAt = System.nanoTime()
        Thread.sleep(4_000)
        assertEquals("no retry before 5 s", 1, source.prepares.get())
        awaitUntil(timeoutMs = 6_000) { source.prepares.get() >= 2 }
        val gapMs = (System.nanoTime() - firstAt) / 1_000_000
        assertEquals("retried once by the timer", 2, source.prepares.get())
        assertTrue("retry after $gapMs ms", gapMs in 4_900..8_000)
        settle()
        assertTrue(run(gate, IntegrityAction.AI_REQUEST).headers.containsKey("Ahaarly-Integrity-Token"))
    }
}
