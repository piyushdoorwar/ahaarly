package com.piyushdoorwar.ahaarly.core.integrity

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * PI-11: what the policy knows about the standard token provider. Held in memory only (PI-15).
 * [attemptsDay] is the IST calendar day [attemptsToday] counts; another day counts as zero.
 */
data class IntegrityPrepareState(
    val providerHeld: Boolean = false,
    val prepareInFlight: Boolean = false,
    val lastAttemptAt: Instant? = null,
    val attemptsToday: Int = 0,
    val attemptsDay: LocalDate? = null,
    val consecutiveTransientFailures: Int = 0,
    val nonRetryableFailure: Boolean = false,
    /** When the held provider was prepared; its age is `now - providerPreparedAt`. */
    val providerPreparedAt: Instant? = null,
) {
    /** A prepare starts: one more attempt in today's IST count. */
    fun started(now: Instant): IntegrityPrepareState {
        val day = IntegrityPreparePolicy.istDay(now)
        val count = if (attemptsDay == day) attemptsToday else 0
        return copy(prepareInFlight = true, lastAttemptAt = now, attemptsToday = count + 1, attemptsDay = day)
    }

    /** A prepare succeeded: the new provider replaces the old one, failures clear. */
    fun succeeded(now: Instant): IntegrityPrepareState = copy(
        providerHeld = true, prepareInFlight = false, providerPreparedAt = now,
        consecutiveTransientFailures = 0, nonRetryableFailure = false,
    )

    /** A prepare failed; a held (older) provider stays in use (PI-11 6). */
    fun failed(errorName: String?): IntegrityPrepareState =
        if (IntegrityErrorCode.isTransient(errorName)) {
            copy(prepareInFlight = false, consecutiveTransientFailures = consecutiveTransientFailures + 1)
        } else {
            copy(prepareInFlight = false, nonRetryableFailure = true)
        }

    /** PI-13: `INTEGRITY_TOKEN_PROVIDER_INVALID` drops the provider so a new one is prepared. */
    fun providerDropped(): IntegrityPrepareState = copy(providerHeld = false, providerPreparedAt = null)

    /**
     * PI-10, PI-11 3, 4: a new configuration ends the failure waits, drops the provider and is
     * prepared at once. The IST day count stays (rule 2), since it limits this app instance.
     */
    fun configurationChanged(): IntegrityPrepareState =
        IntegrityPrepareState(attemptsToday = attemptsToday, attemptsDay = attemptsDay)
}

enum class IntegrityPrepareDecision { Prepare, Wait }

object IntegrityPreparePolicy {
    val IST: ZoneId = ZoneId.of("Asia/Kolkata")
    const val MAX_ATTEMPTS_PER_IST_DAY = 10
    val MIN_GAP: Duration = Duration.ofSeconds(60)
    val REFRESH_AGE: Duration = Duration.ofHours(6)
    /** PI-11 3: the wait after the first, second and third consecutive transient failure. */
    val TRANSIENT_BACKOFF: List<Duration> = listOf(Duration.ofSeconds(5), Duration.ofSeconds(10), Duration.ofSeconds(20))

    /** The IST calendar day (midnight IST, not the phone's food day). */
    fun istDay(now: Instant): LocalDate = now.atZone(IST).toLocalDate()

    /** PI-11: the rules, in order. */
    fun decide(now: Instant, state: IntegrityPrepareState): IntegrityPrepareDecision {
        val wait = IntegrityPrepareDecision.Wait
        // 1. A prepare in flight.
        if (state.prepareInFlight) return wait
        // 2. Ten attempts already this IST day.
        val attempts = if (state.attemptsDay == istDay(now)) state.attemptsToday else 0
        if (attempts >= MAX_ATTEMPTS_PER_IST_DAY) return wait
        val sinceLast = state.lastAttemptAt?.let { Duration.between(it, now) }
        // 3. Transient failures: 5, 10, 20 s after the previous attempt, then wait for a restart
        //    or a configuration change.
        if (state.consecutiveTransientFailures > 0 && !state.nonRetryableFailure) {
            val step = TRANSIENT_BACKOFF.getOrNull(state.consecutiveTransientFailures - 1) ?: return wait
            return if (sinceLast == null || sinceLast >= step) IntegrityPrepareDecision.Prepare else wait
        }
        // 4. A non-retryable failure: wait for a restart or a configuration change.
        if (state.nonRetryableFailure) return wait
        val gapPassed = sinceLast == null || sinceLast >= MIN_GAP
        // 5. No provider held.
        if (!state.providerHeld) return if (gapPassed) IntegrityPrepareDecision.Prepare else wait
        // 6. A provider 6 hours old or older is refreshed; the old one stays in use meanwhile.
        val age = state.providerPreparedAt?.let { Duration.between(it, now) }
        if ((age == null || age >= REFRESH_AGE) && gapPassed) return IntegrityPrepareDecision.Prepare
        // 7. Otherwise.
        return wait
    }
}
