package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.core.chat.*
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class RoomSavedFoodShadowTest {
    private lateinit var db: AhaarlyDatabase
    private lateinit var repository: MyFoodRepository
    private lateinit var settings: SettingsStore
    private val account = SignedInAccount("00000000-0000-0000-0000-000000000001", "fixture@example.invalid", "Fixture")
    private val now = Instant.parse("2026-12-15T12:00:00Z")
    private val permissions = setOf(GraphPermission.LOCAL_READ)
    private val version = HarnessVersion(1, "skill-v1", "tool-v1", "fixture-prompt", "fixture-model", 1)
    private val food = MyFood(name = "Fixture crackers", portion = 100.0, unit = "g",
        nutrients = mapOf("kcal" to 400.0, "protein_g" to 8.0, "carbs_g" to 60.0, "fat_g" to 12.0))
    private val id = "fixture-food"
    private val root = ReadCallbackRequest(ReadCallback.RESOLVE_SAVED_FOOD, GraphAction.ResolveSavedFood(id))
    private val scale = ReadCallbackRequest(ReadCallback.SCALE_PORTION,
        GraphAction.ScalePortion(GraphFood.Exact(id), 25.0, GraphUnit.G))

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AhaarlyDatabase::class.java).build()
        repository = MyFoodRepository(db)
        settings = SettingsStore(RuntimeEnvironment.getApplication())
        runBlocking {
            assertTrue(settings.claimLocalLibrary(account.id))
            settings.saveAccount(account, now.toEpochMilli(), verifiedSignIn = true)
        }
    }
    @After fun close() {
        runBlocking { settings.clearAccount(); settings.setDeletionCheckRequired(false) }
        db.close()
    }

    private suspend fun context(): ReuseContext = ReuseContext(
        GraphScope(account.id, "fixture-turn", LocalDate.parse("2026-12-15"), id,
            requireNotNull(RoomSavedFoodShadow.revision(db, settings, account.id, now)), "intent-v1", GraphProvenance.SAVED_FOOD, "tool-v1", "skill-v1"),
        permissions, now, 2, 0, 30_000)

    private fun graph(context: ReuseContext): ValidatedExecutionGraph {
        val nodes = listOf(
            GraphNode("root", root.action, permissions = permissions, confirmation = GraphConfirmation.READ_ONLY),
            GraphNode("scale", GraphAction.ScalePortion(GraphFood.FromSavedResolution("root"), 25.0, GraphUnit.G),
                setOf("root"), setOf(GraphReceiptGuard("root", GraphOutcome.FOUND)), permissions))
        return (ValidatedExecutionGraph.validate(ExecutionGraph("fixture-graph", scope = context.scope,
            createdAt = now, expiresAt = now.plusSeconds(30), budget = GraphBudget(2, 0, 30_000),
            nodes = nodes), now) as GraphValidation.Accepted).value
    }

    private fun controls() = HarnessShadowControls().also {
        assertTrue(it.enableForSyntheticEvaluation(HarnessSkill.FOOD_LOG, version))
    }
    private fun runner(context: ReuseContext, source: suspend () -> ReuseContext,
        flags: HarnessShadowControls = controls(), clock: () -> Long = { 0L }) =
        RoomSavedFoodShadow(db, settings, flags, HarnessSkill.FOOD_LOG, version, graph(context), source, clock)

    @Test fun RSI_18_real_room_snapshot_matches_ordinary_scaler_and_blocks_replay() = runBlocking {
        repository.save(food, id)
        val original = context()
        val shadow = runner(original, { original })
        val ordinary = NativeSavedFoodRead.execute(root, repository.snapshot())
        assertEquals(RoomShadowComparison.Compared(ordinary.value), shadow.attempt(root))
        val expected = NativeSavedFoodRead.execute(scale, repository.snapshot())
        assertEquals(RoomShadowComparison.Compared(expected.value), shadow.attempt(scale))
        assertTrue(shadow.attempt(scale) is RoomShadowComparison.NormalPath)
        assertEquals(food, repository.snapshot().single().food)
    }

    @Test fun RSI_18_database_edit_and_delete_invalidate_previous_resolution() = runBlocking {
        repository.save(food, id)
        val original = context()
        val shadow = runner(original, { original })
        assertTrue(shadow.attempt(root) is RoomShadowComparison.Compared)
        repository.save(food.copy(name = "Edited fixture"), id)
        assertEquals(RoomShadowComparison.NormalPath(ReuseFailure.CONTEXT_CHANGED), shadow.attempt(scale))
        repository.delete(id)
        assertEquals(RoomShadowComparison.NormalPath(ReuseFailure.CONTEXT_CHANGED), shadow.attempt(scale))
        assertTrue(repository.snapshot().isEmpty())
    }

    @Test fun RSI_18_revocation_after_dispatch_requires_reconciliation_and_no_replay() = runBlocking {
        repository.save(food, id)
        val original = context()
        var reads = 0
        val shadow = runner(original, {
            if (++reads == 2) original.copy(permissions = emptySet()) else original
        })
        assertEquals(RoomShadowComparison.Reconcile(ReuseFailure.PERMISSION_CHANGED), shadow.attempt(root))
        assertEquals(RoomShadowComparison.Reconcile(ReuseFailure.PERMISSION_CHANGED), shadow.attempt(root))
        assertEquals(2, reads)
    }

    @Test fun RSI_18_serialized_attempts_and_budget_cannot_replenish() = runBlocking {
        repository.save(food, id)
        val original = context()
        var nanos = 0L
        val shadow = runner(original, { original }, clock = { nanos })
        val a = async { shadow.attempt(root) }
        val b = async { shadow.attempt(root) }
        val outcomes = listOf(a.await(), b.await())
        assertEquals(1, outcomes.count { it is RoomShadowComparison.Compared })
        assertEquals(1, outcomes.count { it is RoomShadowComparison.NormalPath })
        val timed = runner(original, { original }, clock = { nanos })
        assertTrue(timed.attempt(root) is RoomShadowComparison.Compared)
        nanos = 31_000_000_000L
        assertEquals(RoomShadowComparison.NormalPath(ReuseFailure.BUDGET), timed.attempt(scale))
    }

    @Test fun RSI_18_cancellation_and_disable_reenable_are_terminal() = runBlocking {
        repository.save(food, id)
        val original = context()
        var reads = 0
        val cancelled = runner(original, { if (++reads == 2) original.copy(cancelled = true) else original })
        try { cancelled.attempt(root); fail("Expected cancellation") } catch (_: CancellationException) { }
        try { cancelled.attempt(root); fail("Expected terminal cancellation") } catch (_: CancellationException) { }
        val flags = controls()
        val disabled = runner(original, { original }, flags)
        flags.disable(HarnessSkill.FOOD_LOG)
        flags.enableForSyntheticEvaluation(HarnessSkill.FOOD_LOG, version)
        assertEquals(RoomShadowComparison.NormalPath(ReuseFailure.UNAVAILABLE), disabled.attempt(root))
    }

    @Test fun RSI_18_actual_account_signout_stale_verification_and_deletion_block_reads() = runBlocking {
        repository.save(food, id)
        val original = context()
        val shadow = runner(original, { original })
        assertTrue(shadow.attempt(root) is RoomShadowComparison.Compared)
        settings.clearAccount()
        assertEquals(RoomShadowComparison.NormalPath(ReuseFailure.PERMISSION_CHANGED), shadow.attempt(scale))
        assertNull(RoomSavedFoodShadow.revision(db, settings, account.id, now))
        settings.saveAccount(account, now.toEpochMilli() - 24 * 60 * 60 * 1000L)
        assertNull(RoomSavedFoodShadow.revision(db, settings, account.id, now))
        settings.saveAccount(account, now.toEpochMilli(), verifiedSignIn = true)
        assertEquals(RoomShadowComparison.NormalPath(ReuseFailure.PERMISSION_CHANGED), shadow.attempt(scale))
        settings.setDeletionCheckRequired(true)
        assertNull(RoomSavedFoodShadow.revision(db, settings, account.id, now))
        assertEquals(RoomShadowComparison.NormalPath(ReuseFailure.PERMISSION_CHANGED),
            runner(original, { original }).attempt(root))
    }


    @Test fun RSI_18_stop_during_post_dispatch_state_check_suppresses_comparison() = runBlocking {
        repository.save(food, id)
        val original = context()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var reads = 0
        val shadow = runner(original, {
            if (++reads == 2) {
                entered.complete(Unit)
                release.await()
            }
            original
        })
        val attempt = async {
            try { shadow.attempt(root); false } catch (_: CancellationException) { true }
        }
        entered.await()
        val stop = async(start = CoroutineStart.UNDISPATCHED) { shadow.stop() }
        release.complete(Unit)
        assertTrue(attempt.await())
        stop.await()
        try { shadow.attempt(root); fail("Expected terminal stop") } catch (_: CancellationException) { }
    }

}
