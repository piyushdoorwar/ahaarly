package com.piyushdoorwar.ahaarly.data.db

import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.core.chat.*
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** RSI-18/20: an in-process, comparison-only result. No certificate or omission authority escapes. */
internal sealed interface RoomShadowComparison {
    data class Compared(val value: NativeSavedFoodValue?) : RoomShadowComparison
    data class NormalPath(val reason: ReuseFailure) : RoomShadowComparison
    data class Reconcile(val reason: ReuseFailure) : RoomShadowComparison
}

/**
 * Isolated evaluator over real saved-food state. No production caller or flag.
 * The owner supplies current turn/account/permission state, not model arguments.
 * Room serializes the library read with Room writes; the mutex serializes attempts.
 * Account/settings are independent stores: observed changes are rejected, but this
 * comparison cannot authorize callback omission across those stores.
 */
internal class RoomSavedFoodShadow(
    private val database: AhaarlyDatabase,
    private val settings: SettingsStore,
    private val controls: HarnessShadowControls,
    private val skill: HarnessSkill,
    private val version: HarnessVersion,
    private val graph: ValidatedExecutionGraph,
    private val current: suspend () -> ReuseContext,
    private val monotonicNanos: () -> Long = System::nanoTime,
) {
    private val mutex = Mutex()
    private val started = monotonicNanos()
    private val permit = controls.permitEpoch(skill, version)
    private var runner: NativeSavedFoodShadow? = null
    private var terminal: RoomShadowComparison? = null
    private val stopped = AtomicBoolean(false)
    private var timeCeiling = graph.graph.budget.elapsedMs

    companion object {
        // Hash a canonical ordered local snapshot including raw payload and update
        // metadata. Never persist or emit this revision in telemetry.
        internal suspend fun revision(database: AhaarlyDatabase, settings: SettingsStore,
            accountId: String, now: Instant): String? = database.withTransaction {
            if (!settings.permitsIsolatedSavedFoodRead(accountId, now.toEpochMilli())) null
            else revisionOf(database.dayDao().foods()).takeIf {
                settings.permitsIsolatedSavedFoodRead(accountId, now.toEpochMilli())
            }
        }

        private fun revisionOf(rows: List<StoredFood>): String {
            val bytes = Json.encodeToString(rows).encodeToByteArray()
            return MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }
    }

    private fun remaining(): Long = (timeCeiling -
        TimeUnit.NANOSECONDS.toMillis((monotonicNanos() - started).coerceAtLeast(0))).coerceAtLeast(0)

    private fun finish(reason: ReuseFailure, dispatched: Boolean): RoomShadowComparison {
        runner?.stop()
        return (if (dispatched) RoomShadowComparison.Reconcile(reason)
            else RoomShadowComparison.NormalPath(reason)).also { terminal = it }
    }

    private fun failure(context: ReuseContext, revision: String): ReuseFailure? = when {
        context.cancelled -> ReuseFailure.CANCELLED
        context.scope != graph.graph.scope || revision != graph.graph.scope.dataRevision -> ReuseFailure.CONTEXT_CHANGED
        GraphPermission.LOCAL_READ !in context.permissions -> ReuseFailure.PERMISSION_CHANGED
        !context.sourcesAvailable -> ReuseFailure.UNAVAILABLE
        context.freshReadRequired -> ReuseFailure.FRESH_READ_REQUIRED
        context.now < graph.graph.createdAt || context.now >= graph.graph.expiresAt -> ReuseFailure.EXPIRED
        !context.continuationAllowed || context.remainingSteps < 0 || context.remainingLookups < 0 ||
            context.remainingTimeMs <= 0 || remaining() <= 0 -> ReuseFailure.BUDGET
        else -> null
    }

    private fun budget(context: ReuseContext): ReuseContext {
        // Convert a newly observed remaining budget into a ceiling from the start.
        val elapsed = TimeUnit.NANOSECONDS.toMillis((monotonicNanos() - started).coerceAtLeast(0))
        timeCeiling = minOf(timeCeiling, elapsed + context.remainingTimeMs.coerceIn(0, graph.graph.budget.elapsedMs))
        return context.copy(remainingTimeMs = minOf(context.remainingTimeMs, remaining()),
            permissions = context.permissions.toSet())
    }

    suspend fun attempt(request: ReadCallbackRequest): RoomShadowComparison = mutex.withLock {
        currentCoroutineContext().ensureActive()
        if (stopped.get()) throw CancellationException("Room shadow stopped")
        terminal?.let { return@withLock it }
        if (remaining() <= 0) return@withLock finish(ReuseFailure.BUDGET, false)
        var dispatched = false
        try {
            withTimeout(remaining()) {
                database.withTransaction {
                    val before = budget(current())
                    if (before.cancelled || stopped.get()) throw CancellationException("Room shadow stopped")
                    if (before.scope != graph.graph.scope || GraphPermission.LOCAL_READ !in before.permissions ||
                        !settings.permitsIsolatedSavedFoodRead(before.scope.account, before.now.toEpochMilli()))
                        return@withTransaction finish(ReuseFailure.PERMISSION_CHANGED, false)
                    val revision = revisionOf(database.dayDao().foods())
                    failure(before, revision)?.let { return@withTransaction finish(it, false) }
                    if (controls.permitEpoch(skill, version) != permit || permit == null)
                        return@withTransaction finish(ReuseFailure.UNAVAILABLE, false)
                    val library = MyFoodRepository(database).snapshot()
                    val shadow = runner ?: NativeSavedFoodShadow(controls, skill, version, graph, before, library)
                        .also { runner = it }
                    shadow.update(before, library)
                    val attempts = shadow.attempts()
                    currentCoroutineContext().ensureActive()
                    if (stopped.get()) throw CancellationException("Room shadow stopped")
                    val result = shadow.attempt(request)
                    dispatched = shadow.attempts() != attempts
                    when (val substitution = result.substitution) {
                        is CallbackSubstitution.NormalPath -> return@withTransaction finish(substitution.reason, dispatched)
                        is CallbackSubstitution.Reconcile -> return@withTransaction finish(substitution.reason, true)
                        is CallbackSubstitution.Certified -> Unit
                    }
                    val after = budget(current())
                    currentCoroutineContext().ensureActive()
                    if (after.cancelled || stopped.get()) throw CancellationException("Room shadow stopped")
                    if (!settings.permitsIsolatedSavedFoodRead(after.scope.account, after.now.toEpochMilli()))
                        return@withTransaction finish(ReuseFailure.PERMISSION_CHANGED, dispatched)
                    val reason = failure(after, revisionOf(database.dayDao().foods()))
                        ?: when {
                            after.permissions != before.permissions -> ReuseFailure.PERMISSION_CHANGED
                            after.now < before.now -> ReuseFailure.EXPIRED
                            controls.permitEpoch(skill, version) != permit -> ReuseFailure.UNAVAILABLE
                            else -> null
                        }
                    if (reason != null) return@withTransaction finish(reason, dispatched)
                    shadow.update(after, library)
                    currentCoroutineContext().ensureActive()
                    if (stopped.get()) throw CancellationException("Room shadow stopped")
                    RoomShadowComparison.Compared(result.value)
                }
            }
        } catch (cancelled: CancellationException) {
            stopped.set(true)
            runner?.stop()
            throw cancelled
        } catch (_: Exception) {
            finish(ReuseFailure.UNCERTAIN, dispatched)
        }
    }

    suspend fun stop() {
        // Signal immediately, even while the attempt owns the turn mutex.
        stopped.set(true)
        mutex.withLock { runner?.stop() }
    }
}
