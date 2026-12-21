package com.piyushdoorwar.ahaarly.core.billing

import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** BL-16, BL-17, BL-19: the outbox and sends with a fake Google Play and a fake server. */
class PlayPurchaseSyncTest {
    private var now = Instant.parse("2026-12-21T06:00:00Z")
    private var playList = PurchaseQuery("OK", emptyList())
    private val stored = MemoryOutbox()
    private val sent = CopyOnWriteArrayList<String>()
    private val answers = mutableMapOf<String, PurchaseOutcome>()
    private var grants = 0
    private var blockQuery: CompletableDeferred<Unit>? = null
    private val queryStarted = CompletableDeferred<Unit>()

    private class MemoryOutbox : PurchaseOutboxStore {
        var entries: List<OutboxEntry> = emptyList()
        override suspend fun read() = entries
        override suspend fun write(entries: List<OutboxEntry>) { this.entries = entries }
    }

    private val sync = PlayPurchaseSync(
        source = { queryStarted.complete(Unit); blockQuery?.await(); playList },
        outbox = stored,
        sender = { _, token -> sent += token; answers[token] ?: PurchaseOutcome.RetryLater() },
        onGranted = { grants++ },
        clock = { now },
    )

    private val granted = PurchaseOutcome.Granted(200, "2027-02-19T18:29:59Z")

    @Test fun `BL-16 a purchase is in the outbox before it is sent, and a final answer removes it`() = runBlocking {
        var seenInOutbox = false
        val checking = PlayPurchaseSync({ playList }, stored, { _, token ->
            seenInOutbox = stored.entries.any { it.purchaseToken == token }
            granted
        }, { grants++ }, { now })
        val answered = checking.received(listOf(PlayPurchase("tok", "credits_200", PlayPurchaseState.PURCHASED)))
        assertTrue(seenInOutbox)
        assertEquals(granted, answered.single().outcome)
        assertEquals(emptyList<OutboxEntry>(), stored.entries)
        assertEquals(1, grants)
    }

    @Test fun `BL-17 a kept answer stays in the outbox with its time and outcome`() = runBlocking {
        answers["tok"] = PurchaseOutcome.Pending
        sync.received(listOf(PlayPurchase("tok", "credits_200", PlayPurchaseState.PENDING)))
        val entry = stored.entries.single()
        assertEquals(now, entry.lastSent)
        assertEquals(PurchaseOutcome.PENDING, entry.lastOutcome)
        assertEquals(0, grants)
    }

    @Test fun `BL-16 a purchase in another state is neither kept nor sent`() = runBlocking {
        sync.received(listOf(PlayPurchase("tok", "credits_200", PlayPurchaseState.OTHER)))
        assertEquals(emptyList<String>(), sent)
        assertEquals(emptyList<OutboxEntry>(), stored.entries)
    }

    @Test fun `BL-19 a sync sends Play's purchases and the outbox, and a grant refreshes the summary`() = runBlocking {
        stored.entries = listOf(OutboxEntry("old", "credits_500", now.minusSeconds(3_600)))
        playList = PurchaseQuery("OK", listOf(PlayPurchase("new", "credits_200", PlayPurchaseState.PURCHASED)))
        answers["old"] = granted
        answers["new"] = PurchaseOutcome.RetryLater()
        val result = sync.sync()!!
        assertEquals(listOf("old", "new"), sent)
        assertEquals(2, result.answered.size)
        assertEquals(1, grants)
        assertEquals(listOf("new"), stored.entries.map { it.purchaseToken })
    }

    @Test fun `BL-19 a sync whose Play query fails ends quietly and sends nothing`() = runBlocking {
        stored.entries = listOf(OutboxEntry("old", "credits_500", now.minusSeconds(3_600)))
        playList = PurchaseQuery("SERVICE_DISCONNECTED", emptyList())
        val result = sync.sync()!!
        assertNull(result.playPurchases)
        assertEquals(emptyList<String>(), sent)
    }

    @Test fun `BL-19 no sync runs while one is running`() = runBlocking {
        blockQuery = CompletableDeferred()
        val first = async { sync.sync() }
        queryStarted.await()
        assertNull(sync.sync())
        blockQuery!!.complete(Unit)
        assertTrue(first.await() != null)
    }

    @Test fun `BL-19 a 14-day-old entry is dropped without a send`() = runBlocking {
        stored.entries = listOf(OutboxEntry("old", "credits_500", now.minus(java.time.Duration.ofDays(14))))
        sync.sync()
        assertEquals(emptyList<String>(), sent)
        assertEquals(emptyList<OutboxEntry>(), stored.entries)
    }

    @Test fun `BL-18 Check now sends the kept entry again at once`() = runBlocking {
        sync.received(listOf(PlayPurchase("tok", "credits_200", PlayPurchaseState.PURCHASED)))
        answers["tok"] = granted
        val answered = sync.resend("credits_200")
        assertEquals(listOf("tok", "tok"), sent)
        assertEquals(granted, answered.single().outcome)
        assertEquals(emptyList<OutboxEntry>(), stored.entries)
    }
    @Test fun `BL-20 RecoverOwned finishes the earlier purchase and returns its answer, sending nothing new`() = runBlocking {
        playList = PurchaseQuery("OK", listOf(PlayPurchase("earlier", "credits_200", PlayPurchaseState.PURCHASED)))
        answers["earlier"] = granted
        val earlier = sync.finishEarlier("credits_200")
        assertEquals(PlayPurchaseSync.Earlier.Answered(PurchaseEvent.Answered("credits_200", PlayPurchaseState.PURCHASED, granted)), earlier)
        assertEquals(listOf("earlier"), sent)
        assertEquals(1, grants)
    }

    @Test fun `BL-20 RecoverOwned keeps an earlier purchase sent under a minute ago as held, without sending it again`() = runBlocking {
        answers["earlier"] = PurchaseOutcome.RetryLater()
        sync.received(listOf(PlayPurchase("earlier", "credits_200", PlayPurchaseState.PURCHASED)))
        playList = PurchaseQuery("OK", listOf(PlayPurchase("earlier", "credits_200", PlayPurchaseState.PURCHASED)))
        now = now.plusSeconds(30)
        val earlier = sync.finishEarlier("credits_200")
        assertTrue(earlier is PlayPurchaseSync.Earlier.Held)
        assertEquals("retry_later", (earlier as PlayPurchaseSync.Earlier.Held).entry.lastOutcome)
        assertEquals(listOf("earlier"), sent)
    }

    @Test fun `BL-20 RecoverOwned with nothing held for the product is unknown`() = runBlocking {
        playList = PurchaseQuery("SERVICE_DISCONNECTED", emptyList())
        assertEquals(PlayPurchaseSync.Earlier.Unknown, sync.finishEarlier("credits_200"))
    }
}
