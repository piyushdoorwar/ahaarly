package com.piyushdoorwar.ahaarly.core.chat

import java.util.Collections
import java.util.concurrent.CancellationException

/** RSI-19: closed, native callback identities; no model-supplied names or write operations. */
internal enum class ReadCallback {
    RESOLVE_SAVED_FOOD, SCALE_PORTION, LOOKUP_BARCODE, ROUTE_FALLBACK, CHECK_CONTEXT;

    fun accepts(action: GraphAction): Boolean = when (this) {
        RESOLVE_SAVED_FOOD -> action is GraphAction.ResolveSavedFood
        SCALE_PORTION -> action is GraphAction.ScalePortion && action.food is GraphFood.Exact
        LOOKUP_BARCODE -> action is GraphAction.LookupBarcode
        ROUTE_FALLBACK -> action is GraphAction.RouteFallback
        CHECK_CONTEXT -> action is GraphAction.CheckUnchangedContext
    }
}

/** Constructed by a trusted native callback registration, never by model output. */
internal data class ReadCallbackRequest(val callback: ReadCallback, val action: GraphAction)

/**
 * Inactive adapter contract. A future native owner must serialize this entire attempt
 * with authoritative state/permission changes and cancellation, and use the SAME ordinary
 * tool, validator and budget checks, not an alternative executor. No production adapter
 * is registered here; NativeSavedFoodShadow is synthetic-only. A returned outcome is evidence, not permission to write.
 */
internal interface CertifiedReadAdapter {
    fun currentContext(): ReuseContext
    fun executeRegistered(request: ReadCallbackRequest): ObservedGraphResult
}

/** Local, turn-scoped evidence only. Never serialize, log, or emit to diagnostics. */
internal class CertifiedCallbackReceipt internal constructor(
    val graphId: String,
    val graphVersion: Int,
    val nodeId: String,
    val predecessors: List<CertifiedCallbackReceipt>,
    val resolvedAction: GraphAction,
    val observedResult: ObservedGraphResult,
    val omittedCallback: ReadCallback,
)

internal sealed interface CallbackSubstitution {
    /** The caller may omit precisely this callback only after validated native evidence. */
    data class Certified(val receipt: CertifiedCallbackReceipt) : CallbackSubstitution
    /** No adapter dispatch occurred: continue the existing normal path. */
    data class NormalPath(val reason: ReuseFailure) : CallbackSubstitution
    /** A dispatch may already have occurred. Reconcile, never automatically replay. */
    data class Reconcile(val reason: ReuseFailure) : CallbackSubstitution
}

/**
 * RSI-19 inactive substitution foundation for synthetic/native adapter evaluation.
 * One instance per turn. RSI-20 evaluation and explicit activation are prerequisites
 * to any actual chat integration. This boundary does not itself omit a model call.
 */
internal class CertifiedCallbackSubstitution(
    validated: ValidatedExecutionGraph,
    initialPermissions: Set<GraphPermission>,
) {
    private val graph = validated.graph
    private val session = GuardedDecisionReuse(validated, initialPermissions)
    private val certificates = mutableMapOf<String, CertifiedCallbackReceipt>()
    private var reconciliationRequired: ReuseFailure? = null

    @Synchronized
    fun invalidate(reason: ReuseFailure = ReuseFailure.CANCELLED) {
        session.invalidate(reason)
        certificates.clear()
    }

    /** A pre-dispatch rejection must not erase a previous uncertain dispatch. */
    @Synchronized
    fun rejectBeforeDispatch(reason: ReuseFailure): CallbackSubstitution {
        reconciliationRequired?.let { return CallbackSubstitution.Reconcile(it) }
        invalidate(reason)
        return CallbackSubstitution.NormalPath(reason)
    }

    @Synchronized
    fun attempt(request: ReadCallbackRequest, adapter: CertifiedReadAdapter): CallbackSubstitution {
        reconciliationRequired?.let { return CallbackSubstitution.Reconcile(it) }
        fun normal(reason: ReuseFailure): CallbackSubstitution {
            invalidate(reason)
            return CallbackSubstitution.NormalPath(reason)
        }
        fun reconcile(reason: ReuseFailure): CallbackSubstitution {
            reconciliationRequired = reason
            invalidate(reason)
            return CallbackSubstitution.Reconcile(reason)
        }

        // Registration and fully resolved arguments must match before dispatch.
        if (!request.callback.accepts(request.action)) return normal(ReuseFailure.INVALID_RECEIPT)
        val before = try {
            adapter.currentContext()
        } catch (cancelled: CancellationException) {
            invalidate()
            throw cancelled
        } catch (_: Exception) {
            return normal(ReuseFailure.UNAVAILABLE)
        }
        val claim = when (val decision = session.claim(before)) {
            is ReuseDecision.Eligible -> decision.claim
            is ReuseDecision.Fallback -> return normal(decision.reason)
        }
        if (claim.action != request.action) return normal(ReuseFailure.INVALID_RECEIPT)
        val node = graph.nodes.single { it.id == claim.nodeId }
        val predecessors = node.predecessors.map { id ->
            certificates[id] ?: return normal(ReuseFailure.INVALID_RECEIPT)
        }

        // From this point onward failures are uncertain until the ordinary path reconciles.
        val result: ObservedGraphResult
        val after: ReuseContext
        try {
            result = adapter.executeRegistered(request)
            after = adapter.currentContext()
        } catch (cancelled: CancellationException) {
            reconciliationRequired = ReuseFailure.CANCELLED
            invalidate()
            throw cancelled
        } catch (_: Exception) {
            return reconcile(ReuseFailure.UNCERTAIN)
        }
        session.record(after, claim, result)?.let { return reconcile(it) }
        val receipt = CertifiedCallbackReceipt(
            claim.graphId, claim.graphVersion, claim.nodeId,
            Collections.unmodifiableList(predecessors), claim.action, result, request.callback,
        )
        certificates[claim.nodeId] = receipt
        return CallbackSubstitution.Certified(receipt)
    }
}
