package com.piyushdoorwar.ahaarly.core.chat

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class GuardedDecisionReuseTest {
    private val now = Instant.parse("2026-12-13T12:00:00Z")
    private val scope = GraphScope("account-1", "turn-1", LocalDate.parse("2026-12-13"), "target-1",
        "revision-1", "intent-1", GraphProvenance.SAVED_FOOD, "tool-1", "skill-1")
    private val local = setOf(GraphPermission.LOCAL_READ)
    private val all = local + GraphPermission.CATALOG_READ
    private val context = ReuseContext(scope, all, now, 16, 2, 60_000)
    private val resolve = GraphNode("resolve", GraphAction.ResolveSavedFood("food-123"),
        permissions = local, confirmation = GraphConfirmation.READ_ONLY)
    private val scale = GraphNode("scale", GraphAction.ScalePortion(GraphFood.FromSavedResolution("resolve"), 25.0, GraphUnit.G),
        setOf("resolve"), setOf(GraphReceiptGuard("resolve", GraphOutcome.FOUND)), local)
    private val fallback = GraphNode("fallback", GraphAction.RouteFallback(GraphFallback.NORMAL_MODEL_PATH),
        setOf("resolve"), setOf(GraphReceiptGuard("resolve", GraphOutcome.NOT_FOUND)))
    private val barcode = GraphNode("barcode", GraphAction.LookupBarcode("00012345678905"),
        permissions = setOf(GraphPermission.CATALOG_READ), confirmation = GraphConfirmation.READ_ONLY)

    private fun session(vararg nodes: GraphNode, permissions: Set<GraphPermission> = all): GuardedDecisionReuse {
        val graph = ExecutionGraph("graph-1", scope = scope, createdAt = now, expiresAt = now.plusSeconds(60),
            budget = GraphBudget(16, 2, 60_000), nodes = nodes.toList())
        val validated = (ValidatedExecutionGraph.validate(graph, now) as GraphValidation.Accepted).value
        return GuardedDecisionReuse(validated, permissions)
    }
    private fun claim(s: GuardedDecisionReuse, c: ReuseContext = context) =
        (s.claim(c) as ReuseDecision.Eligible).claim
    private fun denied(s: GuardedDecisionReuse, reason: ReuseFailure, c: ReuseContext = context) =
        assertEquals(ReuseDecision.Fallback(reason), s.claim(c))

    @Test fun `RSI-18 observed exact result resolves one typed continuation and prevents replay`() {
        val s = session(scale, fallback, resolve)
        val first = claim(s)
        assertEquals(resolve.action, first.action)
        denied(s, ReuseFailure.IN_FLIGHT)
        assertNull(s.record(context, first, ObservedGraphResult.SavedFoodFound("food-123")))
        val next = claim(s)
        assertEquals(GraphAction.ScalePortion(GraphFood.Exact("food-123"), 25.0, GraphUnit.G), next.action)
        assertNull(s.record(context, next, ObservedGraphResult.Scaled))
        denied(s, ReuseFailure.NO_ELIGIBLE_NODE)
    }

    @Test fun `RSI-18 definitive miss permits only the guarded fallback`() {
        val s = session(resolve, scale, fallback)
        assertNull(s.record(context, claim(s), ObservedGraphResult.SavedFoodMissing))
        assertEquals(fallback.action, claim(s).action)
    }

    @Test fun `RSI-18 ambiguous roots or continuations never select a branch`() {
        denied(session(resolve, barcode), ReuseFailure.AMBIGUOUS)
        val s = session(resolve, scale, scale.copy(id = "second"))
        assertNull(s.record(context, claim(s), ObservedGraphResult.SavedFoodFound("food-123")))
        denied(s, ReuseFailure.AMBIGUOUS)
    }

    @Test fun `RSI-18 all scope fields are checked and reverting context cannot resurrect a graph`() {
        val changed = listOf(scope.copy(account = "other"), scope.copy(turn = "other"), scope.copy(foodDay = scope.foodDay.plusDays(1)),
            scope.copy(target = "other"), scope.copy(dataRevision = "other"), scope.copy(intentRevision = "other"),
            scope.copy(provenance = GraphProvenance.VERIFIED_BARCODE), scope.copy(toolVersion = "other"), scope.copy(skillVersion = "other"))
        for (value in changed) {
            val s = session(resolve, scale)
            assertNull(s.record(context, claim(s), ObservedGraphResult.SavedFoodFound("food-123")))
            denied(s, ReuseFailure.CONTEXT_CHANGED, context.copy(scope = value))
            denied(s, ReuseFailure.CONTEXT_CHANGED)
        }
    }

    @Test fun `RSI-18 cancellation expiry permissions unavailable sources and caller budgets fail closed`() {
        val cases = listOf(
            ReuseFailure.CANCELLED to context.copy(cancelled = true),
            ReuseFailure.EXPIRED to context.copy(now = now.plusSeconds(60)),
            ReuseFailure.EXPIRED to context.copy(now = now.minusSeconds(1)),
            ReuseFailure.PERMISSION_CHANGED to context.copy(permissions = local),
            ReuseFailure.UNAVAILABLE to context.copy(sourcesAvailable = false),
            ReuseFailure.FRESH_READ_REQUIRED to context.copy(freshReadRequired = true),
            ReuseFailure.BUDGET to context.copy(continuationAllowed = false),
            ReuseFailure.BUDGET to context.copy(remainingSteps = 0),
            ReuseFailure.BUDGET to context.copy(remainingTimeMs = 0),
        )
        for ((reason, current) in cases) denied(session(resolve), reason, current)
        denied(session(barcode), ReuseFailure.BUDGET, context.copy(remainingLookups = 0))
        denied(session(barcode, permissions = local), ReuseFailure.PERMISSION_CHANGED, context.copy(permissions = local))
    }

    @Test fun `RSI-18 mismatched foreign replayed and uncertain receipts invalidate`() {
        val s = session(resolve, scale)
        assertEquals(ReuseFailure.INVALID_RECEIPT, s.record(context, claim(s), ObservedGraphResult.SavedFoodFound("wrong")))
        denied(s, ReuseFailure.INVALID_RECEIPT)
        val a = session(resolve, scale)
        val b = session(resolve, scale)
        claim(b)
        assertEquals(ReuseFailure.INVALID_RECEIPT, b.record(context, claim(a), ObservedGraphResult.SavedFoodFound("food-123")))
        val c = session(resolve, scale)
        val first = claim(c)
        assertNull(c.record(context, first, ObservedGraphResult.SavedFoodFound("food-123")))
        assertEquals(ReuseFailure.INVALID_RECEIPT, c.record(context, first, ObservedGraphResult.SavedFoodFound("food-123")))
        val d = session(resolve, fallback)
        assertEquals(ReuseFailure.UNCERTAIN, d.record(context, claim(d), ObservedGraphResult.Uncertain))
        denied(d, ReuseFailure.UNCERTAIN)
        val e = session(resolve, fallback)
        assertEquals(ReuseFailure.UNAVAILABLE, e.record(context, claim(e), ObservedGraphResult.Unavailable))
    }

    @Test fun `RSI-18 rechecks context when recording a native result`() {
        val s = session(resolve, scale)
        val first = claim(s)
        assertEquals(ReuseFailure.CONTEXT_CHANGED, s.record(context.copy(scope = scope.copy(dataRevision = "new")),
            first, ObservedGraphResult.SavedFoodFound("food-123")))
        denied(s, ReuseFailure.CONTEXT_CHANGED)
        val stopped = session(resolve)
        val pending = claim(stopped)
        stopped.invalidate()
        assertEquals(ReuseFailure.CANCELLED, stopped.record(context, pending, ObservedGraphResult.SavedFoodMissing))
    }
}
