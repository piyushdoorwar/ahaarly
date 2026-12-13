package com.piyushdoorwar.ahaarly.core.chat

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ExecutionGraphTest {
    private val now = Instant.parse("2026-12-13T12:00:00Z")
    private val scope = GraphScope("account-1", "turn-1", LocalDate.parse("2026-12-13"), "target-1",
        "revision-1", "intent-1", GraphProvenance.SAVED_FOOD, "tool-1", "skill-1")
    private val resolve = GraphNode("resolve", GraphAction.ResolveSavedFood("food-123"),
        permissions = setOf(GraphPermission.LOCAL_READ), confirmation = GraphConfirmation.READ_ONLY)
    private val scale = GraphNode("scale", GraphAction.ScalePortion(GraphFood.FromSavedResolution("resolve"), 25.0, GraphUnit.G),
        setOf("resolve"), setOf(GraphReceiptGuard("resolve", GraphOutcome.FOUND)), setOf(GraphPermission.LOCAL_READ))
    private val barcode = GraphNode("barcode", GraphAction.LookupBarcode("00012345678905"),
        permissions = setOf(GraphPermission.CATALOG_READ), confirmation = GraphConfirmation.READ_ONLY)
    private val fallback = GraphNode("fallback", GraphAction.RouteFallback(GraphFallback.LABEL_REVIEW),
        setOf("barcode"), setOf(GraphReceiptGuard("barcode", GraphOutcome.NOT_FOUND)))
    private fun graph(vararg nodes: GraphNode) = ExecutionGraph("graph-1", scope = scope, createdAt = now,
        expiresAt = now.plusSeconds(60), budget = GraphBudget(16, 2, 60_000), nodes = nodes.toList())
    private fun check(graph: ExecutionGraph) = ValidatedExecutionGraph.validate(graph, now)
    private fun rejected(issue: GraphIssue, graph: ExecutionGraph) =
        assertEquals(GraphValidation.Rejected(issue), check(graph))

    @Test fun `RSI-17 validates typed bindings and topological order independent of input ordering`() {
        val context = GraphNode("context", GraphAction.CheckUnchangedContext("revision-1"),
            permissions = setOf(GraphPermission.LOCAL_READ), confirmation = GraphConfirmation.READ_ONLY)
        val valid = (check(graph(scale, fallback, context, resolve, barcode)) as GraphValidation.Accepted).value
        assertTrue(valid.order.indexOf("resolve") < valid.order.indexOf("scale"))
        assertTrue(valid.order.indexOf("barcode") < valid.order.indexOf("fallback"))
        assertEquals(5, valid.order.size)
    }

    @Test fun `RSI-17 rejects versions scopes lifetimes sizes and budgets`() {
        val g = graph(resolve)
        rejected(GraphIssue.VERSION, g.copy(version = 2))
        rejected(GraphIssue.SCOPE, g.copy(scope = scope.copy(account = "")))
        rejected(GraphIssue.LIFETIME, g.copy(expiresAt = now))
        rejected(GraphIssue.LIFETIME, g.copy(expiresAt = now.plusSeconds(121)))
        rejected(GraphIssue.LIFETIME, g.copy(createdAt = now.plusSeconds(1)))
        rejected(GraphIssue.SIZE, g.copy(nodes = emptyList()))
        rejected(GraphIssue.SIZE, g.copy(nodes = List(17) { resolve.copy(id = "node-$it") }))
        rejected(GraphIssue.BUDGET, g.copy(budget = GraphBudget(0, 0, 1)))
        rejected(GraphIssue.BUDGET, g.copy(budget = GraphBudget(1, 0, 60_001)))
        rejected(GraphIssue.BUDGET, graph(barcode).copy(budget = GraphBudget(1, 0, 1000)))
        rejected(GraphIssue.DUPLICATE_ID, graph(resolve, resolve))
    }

    @Test fun `RSI-17 rejects bad arguments permissions confirmation dependencies and guards`() {
        rejected(GraphIssue.ARGUMENT, graph(resolve.copy(action = GraphAction.ResolveSavedFood(" "))))
        rejected(GraphIssue.ARGUMENT, graph(barcode.copy(action = GraphAction.LookupBarcode("123"))))
        rejected(GraphIssue.PERMISSION, graph(barcode.copy(permissions = emptySet())))
        rejected(GraphIssue.CONFIRMATION, graph(resolve.copy(confirmation = GraphConfirmation.PURE)))
        rejected(GraphIssue.DEPENDENCY, graph(scale))
        rejected(GraphIssue.GUARD, graph(resolve, scale.copy(guards = emptySet())))
        rejected(GraphIssue.GUARD, graph(resolve, scale.copy(guards = setOf(GraphReceiptGuard("resolve", GraphOutcome.NOT_FOUND)))))
        rejected(GraphIssue.GUARD, graph(resolve, scale.copy(guards = setOf(GraphReceiptGuard("resolve", GraphOutcome.SCALED)))))
        rejected(GraphIssue.GUARD, graph(fallback.copy(predecessors = emptySet(), guards = emptySet())))
        for (amount in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY))
            rejected(GraphIssue.ARGUMENT, graph(resolve, scale.copy(action = GraphAction.ScalePortion(
                GraphFood.FromSavedResolution("resolve"), amount, GraphUnit.G))))
    }

    @Test fun `RSI-17 rejects cycles even if another root is valid`() {
        val a = resolve.copy(id = "a", predecessors = setOf("b"), guards = setOf(GraphReceiptGuard("b", GraphOutcome.FOUND)))
        val b = resolve.copy(id = "b", predecessors = setOf("a"), guards = setOf(GraphReceiptGuard("a", GraphOutcome.FOUND)))
        rejected(GraphIssue.CYCLE, graph(resolve, a, b))
    }

    @Test fun `RSI-17 accepted graph is detached from caller collections`() {
        val dependencies = mutableSetOf("resolve")
        val nodes = mutableListOf(resolve, scale.copy(predecessors = dependencies))
        val valid = (check(graph(resolve).copy(nodes = nodes)) as GraphValidation.Accepted).value
        dependencies.clear()
        nodes.clear()
        assertEquals(2, valid.graph.nodes.size)
        assertEquals(setOf("resolve"), valid.graph.nodes[1].predecessors)
    }
}
