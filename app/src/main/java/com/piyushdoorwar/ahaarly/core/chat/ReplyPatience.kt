package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** CL-26: slow is said, stuck is ended. The three limits are the spec's defaults. */
internal object ReplyPatience {
    /** No text and no named step for this long: the status line says so. */
    const val SLOW_MS = 15_000L
    /** Not one byte for this long, keep-alives included: the request ends as `network`. */
    const val IDLE_MS = 60_000L
    /** A whole turn, lookups and corrections included, for this long: it ends as `interrupted`. */
    const val TURN_MS = 240_000L

    const val WORKING_TEXT = "Working on your request…"
    const val SLOW_TEXT = "Still working. This can take a little longer."

    fun waitingText(slow: Boolean) = if (slow) SLOW_TEXT else WORKING_TEXT

    /**
     * Runs beside one turn until the caller cancels it. [waiting] is true while the turn shows
     * neither text nor a named step. [pause] is the clock, so tests need no real time.
     */
    suspend fun watch(
        waiting: Flow<Boolean>,
        onSlow: () -> Unit,
        onTurnLimit: () -> Unit,
        pause: suspend (Long) -> Unit = { delay(it) },
    ) = coroutineScope {
        val slow = launch {
            waiting.distinctUntilChanged().collectLatest { if (it) { pause(SLOW_MS); onSlow() } }
        }
        pause(TURN_MS)
        slow.cancel()
        onTurnLimit()
    }
}
