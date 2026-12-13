package com.piyushdoorwar.ahaarly.core.chat

import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class CertifiedCallbackSubstitutionTest {
    private val now = Instant.parse("2026-12-13T12:00:00Z")
    private val scope = GraphScope("account", "turn", LocalDate.parse("2026-12-13"), "target",
        "revision", "intent", GraphProvenance.SAVED_FOOD, "tool", "skill")
    private val permissions = setOf(GraphPermission.LOCAL_READ)
    private val context = ReuseContext(scope, permissions, now, 4, 0, 30_000)
    private val resolve = GraphNode("resolve", GraphAction.ResolveSavedFood("food"),
        permissions = permissions, confirmation = GraphConfirmation.READ_ONLY)
    private val scale = GraphNode("scale", GraphAction.ScalePortion(GraphFood.FromSavedResolution("resolve"), 25.0, GraphUnit.G),
        setOf("resolve"), setOf(GraphReceiptGuard("resolve", GraphOutcome.FOUND)), permissions)
    private val first = ReadCallbackRequest(ReadCallback.RESOLVE_SAVED_FOOD, resolve.action)
    private val next = ReadCallbackRequest(ReadCallback.SCALE_PORTION,
        GraphAction.ScalePortion(GraphFood.Exact("food"), 25.0, GraphUnit.G))

    private fun substitution(vararg nodes: GraphNode): CertifiedCallbackSubstitution {
        val graph = ExecutionGraph("graph", scope = scope, createdAt = now, expiresAt = now.plusSeconds(30),
            budget = GraphBudget(4, 0, 30_000), nodes = nodes.toList())
        val validated = (ValidatedExecutionGraph.validate(graph, now) as GraphValidation.Accepted).value
        return CertifiedCallbackSubstitution(validated, permissions)
    }

    private class Adapter(var state: ReuseContext, var run: (ReadCallbackRequest) -> ObservedGraphResult) : CertifiedReadAdapter {
        val requests = mutableListOf<ReadCallbackRequest>()
        override fun currentContext() = state
        override fun executeRegistered(request: ReadCallbackRequest): ObservedGraphResult {
            requests += request
            return run(request)
        }
    }

    @Test fun `RSI-19 certifies only the exact native outcome and binds predecessor receipts`() {
        val s = substitution(resolve, scale)
        val adapter = Adapter(context) { request ->
            if (request == first) ObservedGraphResult.SavedFoodFound("food") else ObservedGraphResult.Scaled
        }
        val a = (s.attempt(first, adapter) as CallbackSubstitution.Certified).receipt
        val b = (s.attempt(next, adapter) as CallbackSubstitution.Certified).receipt
        assertEquals("graph", b.graphId)
        assertEquals(ExecutionGraphLimits.VERSION, b.graphVersion)
        assertEquals("scale", b.nodeId)
        assertEquals(listOf(a), b.predecessors)
        assertEquals(next.action, b.resolvedAction)
        assertEquals(ObservedGraphResult.Scaled, b.observedResult)
        assertEquals(ReadCallback.SCALE_PORTION, b.omittedCallback)
        assertEquals(listOf(first, next), adapter.requests)
        assertEquals(CallbackSubstitution.NormalPath(ReuseFailure.NO_ELIGIBLE_NODE), s.attempt(next, adapter))
        assertEquals(2, adapter.requests.size)
    }

    @Test fun `RSI-19 wrong callback unresolved binding or different arguments never dispatch`() {
        val adapter = Adapter(context) { error("unexpected dispatch") }
        val requests = listOf(
            first.copy(callback = ReadCallback.SCALE_PORTION),
            first.copy(action = GraphAction.ResolveSavedFood("other")),
            ReadCallbackRequest(ReadCallback.SCALE_PORTION, scale.action),
        )
        requests.forEach { request ->
            assertEquals(CallbackSubstitution.NormalPath(ReuseFailure.INVALID_RECEIPT),
                substitution(resolve, scale).attempt(request, adapter))
        }
        assertTrue(adapter.requests.isEmpty())
    }

    @Test fun `RSI-19 changed context revoked permission and ambiguous graph do not dispatch`() {
        val adapter = Adapter(context.copy(scope = scope.copy(intentRevision = "changed"))) { error("unexpected dispatch") }
        assertEquals(CallbackSubstitution.NormalPath(ReuseFailure.CONTEXT_CHANGED), substitution(resolve).attempt(first, adapter))
        adapter.state = context.copy(permissions = emptySet())
        assertEquals(CallbackSubstitution.NormalPath(ReuseFailure.PERMISSION_CHANGED), substitution(resolve).attempt(first, adapter))
        adapter.state = context
        assertEquals(CallbackSubstitution.NormalPath(ReuseFailure.AMBIGUOUS),
            substitution(resolve, resolve.copy(id = "other")).attempt(first, adapter))
        assertTrue(adapter.requests.isEmpty())
    }

    @Test fun `RSI-19 mismatched or uncertain native outcomes require reconciliation without redispatch`() {
        for ((result, reason) in listOf(
            ObservedGraphResult.SavedFoodFound("other") to ReuseFailure.INVALID_RECEIPT,
            ObservedGraphResult.Uncertain to ReuseFailure.UNCERTAIN,
            ObservedGraphResult.Unavailable to ReuseFailure.UNAVAILABLE,
        )) {
            val s = substitution(resolve)
            val adapter = Adapter(context) { result }
            assertEquals(CallbackSubstitution.Reconcile(reason), s.attempt(first, adapter))
            assertEquals(CallbackSubstitution.Reconcile(reason), s.attempt(first, adapter))
            s.invalidate()
            assertEquals(CallbackSubstitution.Reconcile(reason), s.attempt(first, adapter))
            assertEquals(1, adapter.requests.size)
        }
    }

    @Test fun `RSI-19 post-dispatch context change and transport error never certify`() {
        val s = substitution(resolve)
        val adapter = Adapter(context) { ObservedGraphResult.SavedFoodFound("food") }
        adapter.run = {
            adapter.state = context.copy(scope = scope.copy(dataRevision = "new"))
            ObservedGraphResult.SavedFoodFound("food")
        }
        assertEquals(CallbackSubstitution.Reconcile(ReuseFailure.CONTEXT_CHANGED), s.attempt(first, adapter))
        val failing = Adapter(context) { error("transport failed") }
        val other = substitution(resolve)
        assertEquals(CallbackSubstitution.Reconcile(ReuseFailure.UNCERTAIN), other.attempt(first, failing))
        assertEquals(CallbackSubstitution.Reconcile(ReuseFailure.UNCERTAIN), other.attempt(first, failing))
        assertEquals(1, failing.requests.size)
    }

    @Test fun `RSI-19 cancellation propagates and invalidates without certifying`() {
        val s = substitution(resolve)
        val adapter = Adapter(context) { throw CancellationException("stop") }
        try {
            s.attempt(first, adapter)
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertEquals(CallbackSubstitution.Reconcile(ReuseFailure.CANCELLED), s.attempt(first, adapter))
            assertEquals(1, adapter.requests.size)
        }
    }
}
