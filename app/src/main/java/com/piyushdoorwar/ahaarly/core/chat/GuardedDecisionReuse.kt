package com.piyushdoorwar.ahaarly.core.chat

import java.time.Duration
import java.time.Instant

/** RSI-18: local evidence only; supplied from native authoritative state, never model output. */
internal data class ReuseContext(
    val scope: GraphScope,
    val permissions: Set<GraphPermission>,
    val now: Instant,
    val remainingSteps: Int,
    val remainingLookups: Int,
    val remainingTimeMs: Long,
    val continuationAllowed: Boolean = true,
    val cancelled: Boolean = false,
    val sourcesAvailable: Boolean = true,
    val freshReadRequired: Boolean = false,
)

internal enum class ReuseFailure {
    CONTEXT_CHANGED, PERMISSION_CHANGED, CANCELLED, EXPIRED, UNAVAILABLE, FRESH_READ_REQUIRED,
    BUDGET, AMBIGUOUS, NO_ELIGIBLE_NODE, IN_FLIGHT, INVALID_RECEIPT, UNCERTAIN,
}

internal sealed interface ReuseDecision {
    data class Eligible(val claim: ReuseClaim) : ReuseDecision
    data class Fallback(val reason: ReuseFailure) : ReuseDecision
}

/** Identity-bound, single-use claim; no executable callback or tool handle. */
internal class ReuseClaim internal constructor(
    val graphId: String,
    val graphVersion: Int,
    val nodeId: String,
    val action: GraphAction,
)

/** A result observed by a trusted native adapter after the existing tool/validator returns. */
internal sealed interface ObservedGraphResult {
    data class SavedFoodFound(val exactId: String) : ObservedGraphResult
    data object SavedFoodMissing : ObservedGraphResult
    data class BarcodeFound(val canonicalCode: String) : ObservedGraphResult
    data class BarcodeMissing(val canonicalCode: String) : ObservedGraphResult
    data object Scaled : ObservedGraphResult
    data class ContextUnchanged(val revision: String) : ObservedGraphResult
    data class Routed(val route: GraphFallback) : ObservedGraphResult
    data object Unavailable : ObservedGraphResult
    data object Uncertain : ObservedGraphResult
}

/**
 * RSI-18 inactive eligibility/receipt foundation. Owned by one turn, never serialized or
 * shared. The caller must obtain fresh authoritative context immediately before claim
 * and result recording. This class never invokes a native tool or omits a model callback.
 * The existing caller must enforce its own budgets and validators; RSI-19/20 remain gated.
 */
internal class GuardedDecisionReuse(
    validated: ValidatedExecutionGraph,
    initialPermissions: Set<GraphPermission>,
) {
    private val graph = validated.graph
    private val permissions = initialPermissions.toSet()
    private data class Receipt(val claim: ReuseClaim, val outcome: GraphOutcome, val foodId: String?)
    private val receipts = mutableMapOf<String, Receipt>()
    private var pending: ReuseClaim? = null
    private var terminal: ReuseFailure? = null
    private var steps = 0
    private var lookups = 0
    private var lastNow = graph.createdAt

    /** Terminal invalidation deliberately prevents resurrection after switching back to old context. */
    @Synchronized
    fun invalidate(reason: ReuseFailure = ReuseFailure.CANCELLED) {
        if (terminal == null) terminal = reason
        pending = null
        receipts.clear()
    }

    private fun contextFailure(context: ReuseContext): ReuseFailure? = when {
        terminal != null -> terminal
        context.cancelled -> ReuseFailure.CANCELLED
        context.scope != graph.scope -> ReuseFailure.CONTEXT_CHANGED
        context.permissions != permissions -> ReuseFailure.PERMISSION_CHANGED
        !context.sourcesAvailable -> ReuseFailure.UNAVAILABLE
        context.freshReadRequired -> ReuseFailure.FRESH_READ_REQUIRED
        context.now < lastNow || context.now >= graph.expiresAt ||
            Duration.between(graph.createdAt, context.now) >= Duration.ofMillis(graph.budget.elapsedMs) -> ReuseFailure.EXPIRED
        !context.continuationAllowed || context.remainingTimeMs <= 0 ||
            context.remainingSteps < 0 || context.remainingLookups < 0 -> ReuseFailure.BUDGET
        else -> null
    }

    private fun fallback(reason: ReuseFailure): ReuseDecision.Fallback {
        invalidate(reason)
        return ReuseDecision.Fallback(reason)
    }

    @Synchronized
    fun claim(context: ReuseContext): ReuseDecision {
        contextFailure(context)?.let { return fallback(it) }
        lastNow = context.now
        if (pending != null) return ReuseDecision.Fallback(ReuseFailure.IN_FLIGHT)
        if (steps >= graph.budget.steps || context.remainingSteps == 0) return fallback(ReuseFailure.BUDGET)
        // Guards must match receipts observed in THIS session; no external receipt injection.
        val candidates = graph.nodes.filter { node ->
            node.id !in receipts && node.predecessors.all(receipts::containsKey) &&
                node.guards.all { receipts[it.predecessorId]?.outcome == it.outcome }
        }
        if (candidates.isEmpty()) return fallback(ReuseFailure.NO_ELIGIBLE_NODE)
        // Do not resolve ambiguity by dropping a branch merely because it is not permitted.
        if (candidates.size != 1) return fallback(ReuseFailure.AMBIGUOUS)
        val node = candidates.single()
        if (!permissions.containsAll(node.permissions)) return fallback(ReuseFailure.PERMISSION_CHANGED)
        if (node.action is GraphAction.LookupBarcode &&
            (lookups >= graph.budget.lookups || context.remainingLookups == 0)) return fallback(ReuseFailure.BUDGET)
        val action = when (val original = node.action) {
            is GraphAction.ScalePortion -> when (val food = original.food) {
                is GraphFood.Exact -> original
                is GraphFood.FromSavedResolution -> {
                    val receipt = receipts[food.nodeId] ?: return fallback(ReuseFailure.INVALID_RECEIPT)
                    val id = receipt.foodId ?: return fallback(ReuseFailure.INVALID_RECEIPT)
                    original.copy(food = GraphFood.Exact(id))
                }
            }
            else -> original
        }
        val claim = ReuseClaim(graph.id, graph.version, node.id, action)
        pending = claim
        steps++
        if (action is GraphAction.LookupBarcode) lookups++
        return ReuseDecision.Eligible(claim)
    }

    /** Accept only the exact outstanding native claim and matching observed result. */
    @Synchronized
    fun record(context: ReuseContext, claim: ReuseClaim, result: ObservedGraphResult): ReuseFailure? {
        fun reject(reason: ReuseFailure): ReuseFailure {
            invalidate(reason)
            return reason
        }
        contextFailure(context)?.let { return reject(it) }
        lastNow = context.now
        if (pending !== claim) return reject(ReuseFailure.INVALID_RECEIPT)
        if (result == ObservedGraphResult.Unavailable) return reject(ReuseFailure.UNAVAILABLE)
        if (result == ObservedGraphResult.Uncertain) return reject(ReuseFailure.UNCERTAIN)
        val outcome = when (val action = claim.action) {
            is GraphAction.ResolveSavedFood -> when {
                result is ObservedGraphResult.SavedFoodFound && result.exactId == action.exactId -> GraphOutcome.FOUND
                result == ObservedGraphResult.SavedFoodMissing -> GraphOutcome.NOT_FOUND
                else -> null
            }
            is GraphAction.LookupBarcode -> when {
                result is ObservedGraphResult.BarcodeFound && result.canonicalCode == action.canonicalCode -> GraphOutcome.FOUND
                result is ObservedGraphResult.BarcodeMissing && result.canonicalCode == action.canonicalCode -> GraphOutcome.NOT_FOUND
                else -> null
            }
            is GraphAction.ScalePortion -> GraphOutcome.SCALED.takeIf { result == ObservedGraphResult.Scaled }
            is GraphAction.CheckUnchangedContext -> GraphOutcome.CONTEXT_UNCHANGED.takeIf {
                result is ObservedGraphResult.ContextUnchanged && result.revision == action.revision
            }
            is GraphAction.RouteFallback -> GraphOutcome.ROUTED.takeIf {
                result is ObservedGraphResult.Routed && result.route == action.route
            }
        } ?: return reject(ReuseFailure.INVALID_RECEIPT)
        receipts[claim.nodeId] = Receipt(claim, outcome, (result as? ObservedGraphResult.SavedFoodFound)?.exactId)
        pending = null
        return null
    }
}
