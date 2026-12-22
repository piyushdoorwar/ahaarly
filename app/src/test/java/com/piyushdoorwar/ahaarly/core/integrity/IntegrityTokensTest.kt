package com.piyushdoorwar.ahaarly.core.integrity

import java.time.Instant
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PI-10, PI-13: the token orchestration with a fake Google Play. */
class IntegrityTokensTest {
    private class FakePlay : IntegrityProviderSource {
        val prepares = AtomicInteger()
        val projects = CopyOnWriteArrayList<Long>()
        val hashes = CopyOnWriteArrayList<String>()
        @Volatile var prepareError: String? = null
        @Volatile var prepareDelayMs = 0L
        @Volatile var tokenError: String? = null
        @Volatile var tokenDelayMs = 0L
        @Volatile var token = "tok.EN-_=+/1"

        override suspend fun prepare(cloudProjectNumber: Long): IntegrityTokenProvider {
            prepares.incrementAndGet()
            projects += cloudProjectNumber
            delay(prepareDelayMs)
            prepareError?.let { throw IntegrityException(it) }
            return object : IntegrityTokenProvider {
                override suspend fun request(requestHash: String): String {
                    hashes += requestHash
                    delay(tokenDelayMs)
                    tokenError?.let { throw IntegrityException(it) }
                    return token
                }
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val play = FakePlay()
    @Volatile private var now: Instant = Instant.parse("2026-12-21T06:00:00Z")
    private val tokens = IntegrityTokens(play, scope, clock = { now })
    private val on = IntegrityConfig.On(123456789012, aiWaitMs = 300, voucherWaitMs = 600)
    private fun id() = UUID.randomUUID().toString()

    @After fun stop() = scope.cancel()

    /** Waits until the fake has seen [count] prepares, or fails after two seconds. */
    private suspend fun awaitPrepares(count: Int) = withTimeout(2_000) {
        while (play.prepares.get() < count) delay(5)
    }

    @Test fun `PI-10 one prepare after an On summary, none after an Off one`() = runBlocking {
        tokens.configure(IntegrityConfig.Off)
        delay(100)
        assertEquals(0, play.prepares.get())
        assertFalse(tokens.enabled)

        tokens.configure(on)
        awaitPrepares(1)
        tokens.configure(on)
        delay(100)
        assertEquals("the same summary again", 1, play.prepares.get())
        assertEquals(listOf(123456789012L), play.projects)
        assertTrue(tokens.enabled)
    }

    @Test fun `PI-10 Off drops the provider and stops requesting tokens`() = runBlocking {
        tokens.configure(on)
        assertTrue(tokens.begin(IntegrityAction.AI_REQUEST, id()).headers().containsKey(IntegrityHeaders.TOKEN))
        tokens.configure(IntegrityConfig.Off)
        val requests = play.hashes.size
        assertEquals(emptyMap<String, String>(), tokens.begin(IntegrityAction.AI_REQUEST, id()).headers())
        assertEquals(emptyMap<String, String>(), tokens.begin(IntegrityAction.VOUCHER_REDEEM, id()).headers())
        assertEquals(requests, play.hashes.size)
        assertFalse(tokens.enabled)
    }

    @Test fun `PI-10 a new project number prepares again for that project`() = runBlocking {
        tokens.configure(on)
        awaitPrepares(1)
        tokens.configure(on.copy(cloudProjectNumber = 99))
        awaitPrepares(2)
        assertEquals(listOf(123456789012L, 99L), play.projects)
    }

    @Test fun `PI-13 a token in time is sent with the wait, bound to the request hash`() = runBlocking {
        tokens.configure(on)
        val requestId = id()
        val headers = tokens.begin(IntegrityAction.AI_REQUEST, requestId).headers()
        assertEquals("tok.EN-_=+/1", headers[IntegrityHeaders.TOKEN])
        assertNull(headers[IntegrityHeaders.ERROR])
        assertTrue(headers.getValue(IntegrityHeaders.MS).toLong() in 0..300)
        assertEquals(IntegrityRequestHash.compute(IntegrityAction.AI_REQUEST, requestId), play.hashes.last())
        assertEquals("the wait covered the first prepare", 1, play.prepares.get())
    }

    @Test fun `PI-13 a token later than the budget is sent as TIMEOUT within the budget plus 50 ms`() = runBlocking {
        tokens.configure(on)
        // Warm up the provider and the coroutine machinery first, so the timing measures the wait only.
        tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()
        play.tokenDelayMs = 5_000
        val started = System.nanoTime()
        val headers = tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()
        val tookMs = (System.nanoTime() - started) / 1_000_000
        assertEquals("TIMEOUT", headers[IntegrityHeaders.ERROR])
        assertNull("a late token is discarded", headers[IntegrityHeaders.TOKEN])
        assertTrue("took $tookMs ms", tookMs <= 300 + 50)
        assertTrue(headers.getValue(IntegrityHeaders.MS).toLong() in 290..350)
    }

    @Test fun `PI-13 the voucher wait is its own budget`() = runBlocking {
        tokens.configure(on)
        tokens.begin(IntegrityAction.VOUCHER_REDEEM, id()).headers()
        play.tokenDelayMs = 450
        val headers = tokens.begin(IntegrityAction.VOUCHER_REDEEM, id()).headers()
        assertEquals("450 ms is inside voucherWaitMs 600", "tok.EN-_=+/1", headers[IntegrityHeaders.TOKEN])
        val ai = tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()
        assertEquals("but not inside aiWaitMs 300", "TIMEOUT", ai[IntegrityHeaders.ERROR])
    }

    @Test fun `PI-13 a failing token request lets the action proceed at once with the error code`() = runBlocking {
        tokens.configure(on)
        tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()
        play.tokenError = "NETWORK_ERROR"
        val started = System.nanoTime()
        val headers = tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()
        val tookMs = (System.nanoTime() - started) / 1_000_000
        assertEquals("NETWORK_ERROR", headers[IntegrityHeaders.ERROR])
        assertNull(headers[IntegrityHeaders.TOKEN])
        assertTrue("took $tookMs ms", tookMs < 300)
        play.tokenError = "something odd"
        assertEquals("UNKNOWN", tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()[IntegrityHeaders.ERROR])
    }

    @Test fun `PI-13 the wait covers a prepare in flight`() = runBlocking {
        play.prepareDelayMs = 150
        tokens.configure(on)
        val headers = tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()
        assertEquals("tok.EN-_=+/1", headers[IntegrityHeaders.TOKEN])
        assertTrue(headers.getValue(IntegrityHeaders.MS).toLong() >= 100)
        assertEquals(1, play.prepares.get())
    }

    @Test fun `PI-13 a failed prepare reports its code, then PROVIDER_NOT_READY while the policy waits`() = runBlocking {
        play.prepareError = "CLOUD_PROJECT_NUMBER_IS_INVALID"
        play.prepareDelayMs = 100
        tokens.configure(on)
        assertEquals("CLOUD_PROJECT_NUMBER_IS_INVALID",
            tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()[IntegrityHeaders.ERROR])
        now = now.plusSeconds(3_600)
        val second = tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()
        assertEquals("PROVIDER_NOT_READY", second[IntegrityHeaders.ERROR])
        assertTrue(second.containsKey(IntegrityHeaders.MS))
        assertEquals("PI-11 4: no retry after a non-retryable failure", 1, play.prepares.get())
    }

    @Test fun `PI-13 INTEGRITY_TOKEN_PROVIDER_INVALID drops the provider and a new one is prepared`() = runBlocking {
        tokens.configure(on)
        tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()
        play.tokenError = "INTEGRITY_TOKEN_PROVIDER_INVALID"
        assertEquals("INTEGRITY_TOKEN_PROVIDER_INVALID",
            tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()[IntegrityHeaders.ERROR])
        play.tokenError = null
        // Within 60 s of the last prepare the policy waits, so no provider is held.
        assertEquals("PROVIDER_NOT_READY", tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()[IntegrityHeaders.ERROR])
        assertEquals(1, play.prepares.get())
        now = now.plusSeconds(60)
        assertEquals("tok.EN-_=+/1", tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()[IntegrityHeaders.TOKEN])
        assertEquals(2, play.prepares.get())
    }

    @Test fun `PI-11 a provider 6 hours old is refreshed in the background while the old one stays in use`() = runBlocking {
        tokens.configure(on)
        tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()
        play.prepareDelayMs = 5_000
        now = now.plusSeconds(6 * 3_600)
        val headers = tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()
        assertEquals("the old provider answers", "tok.EN-_=+/1", headers[IntegrityHeaders.TOKEN])
        awaitPrepares(2)
    }

    @Test fun `PI-12 a request id that is not a UUID is sent as UNKNOWN without asking Play`() = runBlocking {
        tokens.configure(on)
        awaitPrepares(1)
        val headers = tokens.begin(IntegrityAction.VOUCHER_REDEEM, "tap-1").headers()
        assertEquals("UNKNOWN", headers[IntegrityHeaders.ERROR])
        assertTrue(play.hashes.isEmpty())
    }

    @Test fun `PI-13 a token the HTTP stack cannot carry is a failure, never a failed action`() = runBlocking {
        tokens.configure(on)
        play.token = "bad\ntoken"
        assertEquals("UNKNOWN", tokens.begin(IntegrityAction.AI_REQUEST, id()).headers()[IntegrityHeaders.ERROR])
    }

    @Test fun `PI-01 the site gate never sends a header`() = runBlocking {
        assertFalse(IntegrityGate.None.enabled)
        assertEquals(emptyMap<String, String>(), IntegrityGate.None.begin(IntegrityAction.AI_REQUEST, id()).headers())
    }
}
