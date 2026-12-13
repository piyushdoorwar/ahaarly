package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.Collections

/**
 * RSI-17: native, turn-local graph shape only. No runner, persistence, serialization,
 * tool registration or model input. A validated graph is not permission to execute.
 * RSI-18 must check current state and actual receipts; RSI-20 gates live activation.
 */
internal object ExecutionGraphLimits {
    const val VERSION = 1
    const val MAX_NODES = 16
    const val MAX_LOOKUPS = 2
    const val MAX_LIFETIME_MS = 120_000L
}

internal enum class GraphPermission { LOCAL_READ, CATALOG_READ }
internal enum class GraphConfirmation { READ_ONLY, PURE }
internal enum class GraphOutcome { FOUND, NOT_FOUND, SCALED, CONTEXT_UNCHANGED, ROUTED }
internal enum class GraphUnit { G, ML, SERVING }
internal enum class GraphFallback { NORMAL_MODEL_PATH, ASK_USER, LABEL_REVIEW }
internal enum class GraphProvenance { SAVED_FOOD, VERIFIED_BARCODE, TURN_CONTEXT }

// Opaque local revision/identity tokens supplied by native callers, never model text.
internal data class GraphScope(
    val account: String,
    val turn: String,
    val foodDay: LocalDate,
    val target: String,
    val dataRevision: String,
    val intentRevision: String,
    val provenance: GraphProvenance,
    val toolVersion: String,
    val skillVersion: String,
)

internal sealed interface GraphFood {
    data class Exact(val id: String) : GraphFood
    /** Only a FOUND receipt from an exact saved-food resolution can supply this binding. */
    data class FromSavedResolution(val nodeId: String) : GraphFood
}

internal sealed interface GraphAction {
    data class ResolveSavedFood(val exactId: String) : GraphAction
    data class ScalePortion(val food: GraphFood, val amount: Double, val unit: GraphUnit) : GraphAction
    data class LookupBarcode(val canonicalCode: String) : GraphAction
    data class RouteFallback(val route: GraphFallback) : GraphAction
    data class CheckUnchangedContext(val revision: String) : GraphAction
}

internal data class GraphReceiptGuard(val predecessorId: String, val outcome: GraphOutcome)

internal data class GraphNode(
    val id: String,
    val action: GraphAction,
    val predecessors: Set<String> = emptySet(),
    val guards: Set<GraphReceiptGuard> = emptySet(),
    val permissions: Set<GraphPermission> = emptySet(),
    val confirmation: GraphConfirmation = GraphConfirmation.PURE,
)

internal data class GraphBudget(val steps: Int, val lookups: Int, val elapsedMs: Long)
internal data class ExecutionGraph(
    val id: String,
    val version: Int = ExecutionGraphLimits.VERSION,
    val scope: GraphScope,
    val createdAt: Instant,
    val expiresAt: Instant,
    val budget: GraphBudget,
    val nodes: List<GraphNode>,
)

internal enum class GraphIssue {
    VERSION, SCOPE, LIFETIME, SIZE, BUDGET, DUPLICATE_ID, ARGUMENT,
    DEPENDENCY, GUARD, PERMISSION, CONFIRMATION, CYCLE,
}

/** Cannot be constructed outside this validator. Collections are detached and unmodifiable. */
internal class ValidatedExecutionGraph private constructor(val graph: ExecutionGraph, val order: List<String>) {
    companion object {
        fun validate(input: ExecutionGraph, now: Instant): GraphValidation {
            fun reject(issue: GraphIssue) = GraphValidation.Rejected(issue)
            if (input.version != ExecutionGraphLimits.VERSION) return reject(GraphIssue.VERSION)
            if (!token(input.id) || !validScope(input.scope)) return reject(GraphIssue.SCOPE)
            val lifetime = Duration.between(input.createdAt, input.expiresAt)
            if (input.createdAt > now || input.expiresAt <= now || lifetime.isNegative || lifetime.isZero ||
                lifetime > Duration.ofMillis(ExecutionGraphLimits.MAX_LIFETIME_MS)) return reject(GraphIssue.LIFETIME)
            if (input.nodes.size !in 1..ExecutionGraphLimits.MAX_NODES) return reject(GraphIssue.SIZE)
            // Reject oversized edge/guard/permission collections before copying or traversal.
            if (input.nodes.any { it.predecessors.size >= ExecutionGraphLimits.MAX_NODES ||
                    it.guards.size >= ExecutionGraphLimits.MAX_NODES || it.permissions.size > GraphPermission.entries.size })
                return reject(GraphIssue.SIZE)
            val nodes = input.nodes.map { it.copy(
                predecessors = Collections.unmodifiableSet(it.predecessors.toSet()),
                guards = Collections.unmodifiableSet(it.guards.toSet()),
                permissions = Collections.unmodifiableSet(it.permissions.toSet()),
            ) }
            val budget = input.budget
            if (budget.steps !in nodes.size..ExecutionGraphLimits.MAX_NODES ||
                budget.lookups !in 0..ExecutionGraphLimits.MAX_LOOKUPS ||
                nodes.count { it.action is GraphAction.LookupBarcode } > budget.lookups ||
                budget.elapsedMs !in 1..ExecutionGraphLimits.MAX_LIFETIME_MS ||
                Duration.ofMillis(budget.elapsedMs) > lifetime) return reject(GraphIssue.BUDGET)
            if (nodes.any { !token(it.id) }) return reject(GraphIssue.ARGUMENT)
            val byId = nodes.associateBy { it.id }
            if (byId.size != nodes.size) return reject(GraphIssue.DUPLICATE_ID)
            for (node in nodes) {
                if (node.id in node.predecessors || node.predecessors.any { it !in byId })
                    return reject(GraphIssue.DEPENDENCY)
                if (node.guards.size != node.predecessors.size ||
                    node.guards.map { it.predecessorId }.toSet() != node.predecessors ||
                    node.guards.any { it.outcome !in outcomes(byId.getValue(it.predecessorId).action) })
                    return reject(GraphIssue.GUARD)
                if (node.permissions != permissions(node.action)) return reject(GraphIssue.PERMISSION)
                if (node.confirmation != confirmation(node.action)) return reject(GraphIssue.CONFIRMATION)
                when (val action = node.action) {
                    is GraphAction.ResolveSavedFood -> if (!token(action.exactId)) return reject(GraphIssue.ARGUMENT)
                    is GraphAction.LookupBarcode -> if (canonicalBarcode(action.canonicalCode) != action.canonicalCode)
                        return reject(GraphIssue.ARGUMENT)
                    is GraphAction.CheckUnchangedContext -> if (action.revision != input.scope.dataRevision)
                        return reject(GraphIssue.ARGUMENT)
                    is GraphAction.ScalePortion -> {
                        if (!action.amount.isFinite() || action.amount <= 0) return reject(GraphIssue.ARGUMENT)
                        when (val food = action.food) {
                            is GraphFood.Exact -> if (!token(food.id)) return reject(GraphIssue.ARGUMENT)
                            is GraphFood.FromSavedResolution -> {
                                if (byId[food.nodeId]?.action !is GraphAction.ResolveSavedFood ||
                                    GraphReceiptGuard(food.nodeId, GraphOutcome.FOUND) !in node.guards)
                                    return reject(GraphIssue.GUARD)
                            }
                        }
                    }
                    is GraphAction.RouteFallback -> {
                        // No speculative fallback: only an observed, definitive lookup miss.
                        if (node.guards.none { guard ->
                                guard.outcome == GraphOutcome.NOT_FOUND &&
                                    byId[guard.predecessorId]?.action.let {
                                        it is GraphAction.ResolveSavedFood || it is GraphAction.LookupBarcode
                                    }
                            }) return reject(GraphIssue.GUARD)
                        if (action.route == GraphFallback.LABEL_REVIEW &&
                            node.guards.none { it.outcome == GraphOutcome.NOT_FOUND &&
                                byId[it.predecessorId]?.action is GraphAction.LookupBarcode })
                            return reject(GraphIssue.GUARD)
                    }
                }
            }
            // Kahn's algorithm; bounded by MAX_NODES. Reject cycles, including disconnected cycles.
            val remaining = nodes.associate { it.id to it.predecessors.size }.toMutableMap()
            val ready = ArrayDeque(nodes.filter { it.predecessors.isEmpty() }.map { it.id })
            val order = mutableListOf<String>()
            while (ready.isNotEmpty()) {
                val id = ready.removeFirst()
                order += id
                nodes.filter { id in it.predecessors }.forEach {
                    val count = remaining.getValue(it.id) - 1
                    remaining[it.id] = count
                    if (count == 0) ready.addLast(it.id)
                }
            }
            if (order.size != nodes.size) return reject(GraphIssue.CYCLE)
            return GraphValidation.Accepted(ValidatedExecutionGraph(
                input.copy(nodes = Collections.unmodifiableList(nodes)),
                Collections.unmodifiableList(order),
            ))
        }

        private fun token(value: String) = value.length in 1..128 &&
            value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "-_.:" }

        private fun validScope(scope: GraphScope) = listOf(scope.account, scope.turn, scope.target,
            scope.dataRevision, scope.intentRevision, scope.toolVersion, scope.skillVersion).all(::token)

        private fun permissions(action: GraphAction): Set<GraphPermission> = when (action) {
            is GraphAction.ResolveSavedFood, is GraphAction.CheckUnchangedContext -> setOf(GraphPermission.LOCAL_READ)
            is GraphAction.ScalePortion -> setOf(GraphPermission.LOCAL_READ)
            is GraphAction.LookupBarcode -> setOf(GraphPermission.CATALOG_READ)
            is GraphAction.RouteFallback -> emptySet()
        }

        private fun confirmation(action: GraphAction): GraphConfirmation = when (action) {
            is GraphAction.ResolveSavedFood, is GraphAction.LookupBarcode, is GraphAction.CheckUnchangedContext ->
                GraphConfirmation.READ_ONLY
            is GraphAction.ScalePortion, is GraphAction.RouteFallback -> GraphConfirmation.PURE
        }

        private fun outcomes(action: GraphAction): Set<GraphOutcome> = when (action) {
            is GraphAction.ResolveSavedFood, is GraphAction.LookupBarcode -> setOf(GraphOutcome.FOUND, GraphOutcome.NOT_FOUND)
            is GraphAction.ScalePortion -> setOf(GraphOutcome.SCALED)
            is GraphAction.RouteFallback -> setOf(GraphOutcome.ROUTED)
            is GraphAction.CheckUnchangedContext -> setOf(GraphOutcome.CONTEXT_UNCHANGED)
        }
    }
}

internal sealed interface GraphValidation {
    data class Accepted(val value: ValidatedExecutionGraph) : GraphValidation
    data class Rejected(val issue: GraphIssue) : GraphValidation
}
