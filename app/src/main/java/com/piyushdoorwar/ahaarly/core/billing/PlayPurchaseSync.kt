package com.piyushdoorwar.ahaarly.core.billing

import java.time.Instant
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** BL-19: Google Play's list of owned one-time purchases, with the response code's name. */
data class PurchaseQuery(val responseCode: String, val purchases: List<PlayPurchase>)

/** BL-19: `queryPurchasesAsync` for one-time products behind an interface, so JVM tests use a fake. */
fun interface PlayPurchaseSource {
    suspend fun queryPurchases(): PurchaseQuery
}

/** BL-16: the app's private outbox (not in backups or Drive sync). */
interface PurchaseOutboxStore {
    suspend fun read(): List<OutboxEntry>
    suspend fun write(entries: List<OutboxEntry>)
}

/** BL-17: one `POST /api/credits/play/purchases`, already mapped by [PurchaseOutcome.fromResponse]. */
fun interface PurchaseSender {
    suspend fun send(productId: String, purchaseToken: String): PurchaseOutcome
}

/** What happened to one purchase, for the Buy credits page (BL-18). */
sealed interface PurchaseEvent {
    val productId: String
    val state: PlayPurchaseState

    /** The purchase is being sent ("Confirming your purchase"). */
    data class Sending(override val productId: String, override val state: PlayPurchaseState) : PurchaseEvent

    /** The server answered (or did not); [outcome] says what. */
    data class Answered(
        override val productId: String,
        override val state: PlayPurchaseState,
        val outcome: PurchaseOutcome,
    ) : PurchaseEvent
}

/**
 * BL-16, BL-17, BL-19: writes Google Play's purchases to the outbox before sending them, sends one
 * at a time, applies each answer to the outbox, and runs the purchase sync. It never grants or
 * consumes anything itself (BL-03). [onGranted] refreshes the credits summary.
 */
class PlayPurchaseSync(
    private val source: PlayPurchaseSource,
    private val outbox: PurchaseOutboxStore,
    private val sender: PurchaseSender,
    private val onGranted: () -> Unit,
    private val clock: () -> Instant = Instant::now,
) {
    private val outboxLock = Mutex()
    private val sendLock = Mutex()
    private val syncLock = Mutex()
    private val _events = MutableSharedFlow<PurchaseEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<PurchaseEvent> = _events.asSharedFlow()

    /** The result of one sync: Google Play's list (null when the sync ended early) and what was sent. */
    data class SyncResult(val playPurchases: List<PlayPurchase>?, val answered: List<PurchaseEvent.Answered>)

    /**
     * BL-19: one purchase sync. Returns null when a sync is already running (no two run at once),
     * unless [waitIfRunning] is set, which waits for it and then runs another (BL-20 RecoverOwned).
     */
    suspend fun sync(waitIfRunning: Boolean = false): SyncResult? {
        if (waitIfRunning) syncLock.lock() else if (!syncLock.tryLock()) return null
        try {
            val query = try {
                source.queryPurchases()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            // BL-20: during a sync, every outcome except OK just ends the sync quietly.
            if (query == null || BillingOutcome.forLaunch(query.responseCode) != BillingOutcome.Ok) {
                return SyncResult(null, emptyList())
            }
            val plan = outboxLock.withLock {
                val held = outbox.read()
                val plan = PurchaseSyncPlan.plan(clock(), query.purchases, held)
                if (plan.add.isNotEmpty() || plan.drop.isNotEmpty()) {
                    val dropped = plan.drop.mapTo(mutableSetOf()) { it.purchaseToken }
                    outbox.write(held.filter { it.purchaseToken !in dropped } + plan.add)
                }
                plan
            }
            val states = query.purchases.associate { it.purchaseToken to it.state }
            val answered = plan.send.mapNotNull { entry ->
                send(entry.purchaseToken, entry.productId, states[entry.purchaseToken] ?: PlayPurchaseState.OTHER, quiet = true)
            }
            return SyncResult(query.purchases, answered)
        } finally {
            syncLock.unlock()
        }
    }

    /**
     * BL-16: purchases from `onPurchasesUpdated`. Each one `PURCHASED` or `PENDING` is written to
     * the outbox first, then sent (BL-17).
     */
    suspend fun received(purchases: List<PlayPurchase>): List<PurchaseEvent.Answered> {
        val wanted = purchases.filter { it.state == PlayPurchaseState.PURCHASED || it.state == PlayPurchaseState.PENDING }
            .distinctBy { it.purchaseToken }
        if (wanted.isEmpty()) return emptyList()
        outboxLock.withLock {
            val held = outbox.read()
            val known = held.mapTo(mutableSetOf()) { it.purchaseToken }
            val now = clock()
            val added = wanted.filter { it.purchaseToken !in known }.map { OutboxEntry(it.purchaseToken, it.productId, now) }
            if (added.isNotEmpty()) outbox.write(held + added)
        }
        return wanted.mapNotNull { send(it.purchaseToken, it.productId, it.state, quiet = false) }
    }

    /** BL-17, BL-18 **Check now**: sends every entry of [productId] still in the outbox again, now. */
    suspend fun resend(productId: String): List<PurchaseEvent.Answered> {
        val entries = outboxLock.withLock { outbox.read() }.filter { it.productId == productId }
        return entries.mapNotNull { send(it.purchaseToken, it.productId, PlayPurchaseState.PURCHASED, quiet = false) }
    }

    /** BL-18, BL-20 RecoverOwned: what is known of an earlier purchase of one product after a sync. */
    sealed interface Earlier {
        /** This sync sent it; [answer] is the server's answer. */
        data class Answered(val answer: PurchaseEvent.Answered) : Earlier

        /** Not sent by this sync (sent under a minute ago, or a pending wait, BL-19) but still in the outbox. */
        data class Held(val entry: OutboxEntry) : Earlier

        /** Nothing of it is held (the sync ended early, or Google Play lists nothing for the product). */
        data object Unknown : Earlier
    }

    /**
     * BL-18, BL-20 RecoverOwned: runs a purchase sync (waiting for one already running) and returns
     * the earlier purchase of [productId]. It never opens Google Play's purchase sheet: the user taps
     * the row again to buy another pack (changed 2026-12-21).
     */
    suspend fun finishEarlier(productId: String): Earlier {
        val result = sync(waitIfRunning = true)
        result?.answered?.lastOrNull { it.productId == productId }?.let { return Earlier.Answered(it) }
        val held = outboxLock.withLock { outbox.read() }.filter { it.productId == productId }.maxByOrNull { it.firstSeen }
        return held?.let { Earlier.Held(it) } ?: Earlier.Unknown
    }

    /** True while the outbox holds an entry for [productId]. */
    suspend fun holds(productId: String): Boolean = outboxLock.withLock { outbox.read() }.any { it.productId == productId }

    private suspend fun send(token: String, productId: String, state: PlayPurchaseState, quiet: Boolean): PurchaseEvent.Answered? =
        sendLock.withLock {
            // The entry may have been finished by another send while this one waited.
            if (outboxLock.withLock { outbox.read() }.none { it.purchaseToken == token }) return@withLock null
            if (!quiet) _events.tryEmit(PurchaseEvent.Sending(productId, state))
            val outcome = try {
                sender.send(productId, token)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                PurchaseOutcome.RetryLater()
            }
            outboxLock.withLock {
                val held = outbox.read()
                val now = clock()
                outbox.write(
                    if (outcome.final) held.filter { it.purchaseToken != token }
                    else held.map { if (it.purchaseToken == token) it.sent(now, outcome) else it },
                )
            }
            if (outcome is PurchaseOutcome.Granted) onGranted()
            // BL-19: a sync's answers show no message; only the page's own purchase is reported.
            PurchaseEvent.Answered(productId, state, outcome).also { if (!quiet) _events.tryEmit(it) }
        }
}
