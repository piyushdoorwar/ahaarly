package com.piyushdoorwar.ahaarly.core.chat

import java.util.PriorityQueue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplyPatienceTest {
    /** A clock moved by hand: nothing here waits for real time. */
    private class Clock {
        private class Alarm(val at: Long, val ring: CompletableDeferred<Unit>)
        private val alarms = PriorityQueue<Alarm>(compareBy { it.at })
        var now = 0L
            private set

        suspend fun pause(ms: Long) = Alarm(now + ms, CompletableDeferred()).also(alarms::add).ring.await()

        suspend fun moveTo(time: Long) {
            settle()
            while (alarms.peek()?.let { it.at <= time } == true) {
                val next = alarms.poll()
                now = next.at
                next.ring.complete(Unit)
                settle()
            }
            now = time
            settle()
        }

        private suspend fun settle() = repeat(20) { yield() }
    }

    private class Turn(val clock: Clock, val waiting: MutableStateFlow<Boolean>) {
        val slowAt = mutableListOf<Long>()
        val endedAt = mutableListOf<Long>()
    }

    private fun turn(check: suspend (Turn) -> Unit) = runBlocking {
        val turn = Turn(Clock(), MutableStateFlow(true))
        val job = launch {
            ReplyPatience.watch(turn.waiting, onSlow = { turn.slowAt += turn.clock.now },
                onTurnLimit = { turn.endedAt += turn.clock.now }, pause = turn.clock::pause)
        }
        check(turn)
        job.cancel()
    }

    @Test fun `CL-26 a turn with no text and no step says so at 15 seconds`() = turn {
        it.clock.moveTo(14_999)
        assertEquals(emptyList<Long>(), it.slowAt)
        it.clock.moveTo(15_000)
        assertEquals(listOf(15_000L), it.slowAt)
    }

    @Test fun `CL-26 text or a named step starts the 15 seconds again`() = turn {
        it.clock.moveTo(10_000)
        it.waiting.value = false
        it.clock.moveTo(40_000)
        assertEquals(emptyList<Long>(), it.slowAt)
        it.waiting.value = true
        it.clock.moveTo(54_999)
        assertEquals(emptyList<Long>(), it.slowAt)
        it.clock.moveTo(55_000)
        assertEquals(listOf(55_000L), it.slowAt)
    }

    @Test fun `CL-26 a whole turn ends once at 4 minutes, however much text it showed`() = turn {
        it.waiting.value = false
        it.clock.moveTo(239_999)
        assertEquals(emptyList<Long>(), it.endedAt)
        it.clock.moveTo(240_000)
        assertEquals(listOf(240_000L), it.endedAt)
        it.clock.moveTo(900_000)
        assertEquals(1, it.endedAt.size)
        assertEquals(emptyList<Long>(), it.slowAt)
    }

    @Test fun `CL-26 a turn that finished or was stopped has no limit left`() = runBlocking {
        val clock = Clock()
        val seen = mutableListOf<String>()
        val job = launch {
            ReplyPatience.watch(MutableStateFlow(true), { seen += "slow" }, { seen += "limit" }, clock::pause)
        }
        clock.moveTo(5_000)
        job.cancel()
        clock.moveTo(900_000)
        assertEquals(emptyList<String>(), seen)
    }

    @Test fun `CL-26 the limits and the words are the ones in the spec`() {
        assertEquals(listOf(15_000L, 60_000L, 240_000L), listOf(ReplyPatience.SLOW_MS, ReplyPatience.IDLE_MS, ReplyPatience.TURN_MS))
        assertEquals("Working on your request…", ReplyPatience.waitingText(slow = false))
        assertEquals("Still working. This can take a little longer.", ReplyPatience.waitingText(slow = true))
    }
}
