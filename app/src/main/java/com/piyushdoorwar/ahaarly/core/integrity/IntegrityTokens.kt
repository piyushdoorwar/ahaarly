package com.piyushdoorwar.ahaarly.core.integrity

import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** PI-13: a Play library failure, carrying the library's error code name (or null when unknown). */
class IntegrityException(val code: String?) : Exception(code ?: "UNKNOWN")

/** PI-10, PI-13: Google Play behind a small interface, so JVM tests use a fake. */
interface IntegrityProviderSource {
    /** Prepares a standard token provider; throws [IntegrityException] on a Play failure. */
    suspend fun prepare(cloudProjectNumber: Long): IntegrityTokenProvider
}

/** A prepared standard token provider. */
interface IntegrityTokenProvider {
    /** Requests one token bound to [requestHash]; throws [IntegrityException] on a Play failure. */
    suspend fun request(requestHash: String): String
}

/** PI-13: one action's token request, started as soon as its request id exists. */
interface IntegrityAttempt {
    /**
     * Waits for the token at most the action's budget, counted from the start, and returns the
     * PI-14 headers to add. Never throws except for cancellation, never retries.
     */
    suspend fun headers(): Map<String, String>

    /** The `site` flavor and integrity `Off`: no headers at all. */
    object None : IntegrityAttempt {
        override suspend fun headers(): Map<String, String> = emptyMap()
    }
}

/** What the hosted AI and voucher callers see (PI-03). */
interface IntegrityGate {
    /** True while the configuration is `On` and this build requests tokens. */
    val enabled: Boolean

    fun begin(action: IntegrityAction, requestId: String?): IntegrityAttempt

    /**
     * BL-61: action `play_purchase`, bound to the purchase token (`IntegrityRequestHash.computeForPurchase`).
     * A gate that does not request tokens adds nothing.
     */
    fun beginPurchase(purchaseToken: String): IntegrityAttempt = IntegrityAttempt.None

    /** The `site` flavor, and tests: never requests a token, never sends a header (PI-01). */
    object None : IntegrityGate {
        override val enabled: Boolean = false
        override fun begin(action: IntegrityAction, requestId: String?): IntegrityAttempt = IntegrityAttempt.None
    }
}

/**
 * PI-10, PI-11, PI-13: holds the standard token provider in memory (PI-15), warms it up in the
 * background through [IntegrityPreparePolicy], and gets each action's token within its wait budget.
 * [scope] must run off the main thread. [clock] gives the policy's wall time; [elapsedMs] a
 * monotonic millisecond counter for the waits.
 */
class IntegrityTokens(
    private val source: IntegrityProviderSource,
    private val scope: CoroutineScope,
    private val clock: () -> Instant = Instant::now,
    private val elapsedMs: () -> Long = { System.nanoTime() / 1_000_000 },
) : IntegrityGate {
    private val lock = Any()
    private var config: IntegrityConfig = IntegrityConfig.Off
    private var state = IntegrityPrepareState()
    private var provider: IntegrityTokenProvider? = null
    private var inFlight: Deferred<Prepared>? = null
    /** Rises on every configuration change, so a prepare for an older one is discarded. */
    private var generation = 0L
    private var retryJob: Job? = null

    override val enabled: Boolean get() = synchronized(lock) { config is IntegrityConfig.On }

    /** PI-10: a new configuration from the credits summary (fresh or remembered). */
    fun configure(next: IntegrityConfig) {
        synchronized(lock) {
            if (next == config) return
            val previous = config
            config = next
            val sameProject = previous is IntegrityConfig.On && next is IntegrityConfig.On &&
                previous.cloudProjectNumber == next.cloudProjectNumber
            if (sameProject) {
                // Only the waits changed: keep the provider, end any failure wait (PI-11 3, 4).
                state = state.copy(consecutiveTransientFailures = 0, nonRetryableFailure = false)
            } else {
                generation++
                inFlight?.cancel()
                inFlight = null
                provider = null
                retryJob?.cancel()
                retryJob = null
                state = state.configurationChanged()
            }
        }
        maybePrepare()
    }

    /** PI-11: starts a background prepare when the policy says so. */
    fun maybePrepare() {
        synchronized(lock) {
            val on = config as? IntegrityConfig.On ?: return
            val now = clock()
            if (IntegrityPreparePolicy.decide(now, state) != IntegrityPrepareDecision.Prepare) return
            state = state.started(now)
            val myGeneration = generation
            val job = scope.async(start = CoroutineStart.LAZY) { prepare(on.cloudProjectNumber, myGeneration) }
            inFlight = job
            job.start()
        }
    }

    /** A finished prepare: the provider, or the Play error name (null when unknown). */
    private class Prepared(val provider: IntegrityTokenProvider?, val error: String?)

    private suspend fun prepare(cloudProjectNumber: Long, myGeneration: Long): Prepared {
        val outcome = try {
            Prepared(source.prepare(cloudProjectNumber), null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IntegrityException) {
            Prepared(null, e.code)
        } catch (_: Exception) {
            Prepared(null, null)
        }
        var retryAfter: Duration? = null
        synchronized(lock) {
            if (myGeneration != generation) return Prepared(null, outcome.error)
            inFlight = null
            if (outcome.provider != null) {
                provider = outcome.provider
                state = state.succeeded(clock())
            } else {
                state = state.failed(outcome.error)
                // PI-11 3: Google's background retry schedule, 5, 10, then 20 seconds.
                if (IntegrityErrorCode.isTransient(outcome.error) && !state.nonRetryableFailure) {
                    retryAfter = IntegrityPreparePolicy.TRANSIENT_BACKOFF.getOrNull(state.consecutiveTransientFailures - 1)
                }
            }
        }
        retryAfter?.let { backoff ->
            val retry = scope.launch {
                delay(backoff.toMillis())
                maybePrepare()
            }
            synchronized(lock) {
                if (myGeneration == generation) retryJob = retry else retry.cancel()
            }
        }
        return outcome
    }

    /** PI-13 1: starts the token request now, in parallel with the rest of the request's preparation. */
    override fun begin(action: IntegrityAction, requestId: String?): IntegrityAttempt =
        start(action) { IntegrityRequestHash.compute(action, requestId) }

    /** BL-61: the same as [begin], with the purchase token as the bound value and the purchase wait. */
    override fun beginPurchase(purchaseToken: String): IntegrityAttempt =
        start(IntegrityAction.PLAY_PURCHASE) { IntegrityRequestHash.computeForPurchase(purchaseToken) }

    private inline fun start(action: IntegrityAction, requestHash: () -> String?): IntegrityAttempt {
        val on = synchronized(lock) { config as? IntegrityConfig.On } ?: return IntegrityAttempt.None
        val startedAt = elapsedMs()
        val budget = on.waitMs(action)
        val hash = requestHash()
            ?: return Settled(IntegrityResult.Error(IntegrityErrorCode.UNKNOWN))
        // A provider 6 hours old, or none after the gap, is prepared in the background (PI-11).
        maybePrepare()
        val token = scope.async { obtain(hash) }
        return Waiting(token, budget, startedAt)
    }

    private suspend fun obtain(hash: String): IntegrityResult {
        val (held, preparing) = synchronized(lock) { provider to inFlight }
        val ready = held ?: if (preparing == null) {
            return IntegrityResult.Error(IntegrityErrorCode.PROVIDER_NOT_READY)
        } else {
            // PI-13 2: the action's wait covers a prepare in flight.
            val prepared = preparing.await()
            prepared.provider ?: return IntegrityResult.Error(IntegrityErrorCode.normalise(prepared.error))
        }
        return try {
            val value = ready.request(hash)
            if (usableHeaderValue(value)) IntegrityResult.Token(value) else IntegrityResult.Error(IntegrityErrorCode.UNKNOWN)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IntegrityException) {
            if (e.code == IntegrityErrorCode.INTEGRITY_TOKEN_PROVIDER_INVALID) {
                synchronized(lock) {
                    if (provider === ready) {
                        provider = null
                        state = state.providerDropped()
                    }
                }
                maybePrepare()
            }
            IntegrityResult.Error(IntegrityErrorCode.normalise(e.code))
        } catch (_: Exception) {
            IntegrityResult.Error(IntegrityErrorCode.UNKNOWN)
        }
    }

    /** A token the HTTP stack would refuse as a header value is a failure, never a failed action. */
    private fun usableHeaderValue(value: String): Boolean =
        value.isNotEmpty() && value.all { it in '!'..'~' }

    private inner class Waiting(
        private val token: Deferred<IntegrityResult>,
        private val budgetMs: Long,
        private val startedAt: Long,
    ) : IntegrityAttempt {
        override suspend fun headers(): Map<String, String> {
            val remaining = budgetMs - (elapsedMs() - startedAt)
            // PI-13 2, 5: the action goes on when the token arrives or the wait ends, whichever is first.
            val result = try {
                (if (remaining > 0) withTimeoutOrNull(remaining) { token.await() } else null)
                    ?: IntegrityResult.Error(IntegrityErrorCode.TIMEOUT).also {
                        // PI-13 3: a token arriving later is discarded.
                        token.cancel()
                    }
            } catch (e: CancellationException) {
                // The action's own cancellation goes on; a cancelled token request never fails the action.
                currentCoroutineContext().ensureActive()
                IntegrityResult.Error(IntegrityErrorCode.UNKNOWN)
            }
            return IntegrityHeaders.of(result, elapsedMs() - startedAt)
        }
    }

    /** PI-13: no token was requested (the id is not a UUID), so nothing was waited for: Ms is 0. */
    private class Settled(private val result: IntegrityResult) : IntegrityAttempt {
        override suspend fun headers(): Map<String, String> = IntegrityHeaders.of(result, 0)
    }
}
