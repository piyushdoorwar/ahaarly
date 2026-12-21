package com.piyushdoorwar.ahaarly.ui.settings

import android.app.Activity
import android.app.Application
import java.lang.ref.WeakReference
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.billing.BillingOutcome
import com.piyushdoorwar.ahaarly.core.billing.PackRow
import com.piyushdoorwar.ahaarly.core.billing.PackRows
import com.piyushdoorwar.ahaarly.core.billing.PlayBillingConfig
import com.piyushdoorwar.ahaarly.core.billing.PlayBillingText
import com.piyushdoorwar.ahaarly.core.billing.PlayPurchaseState
import com.piyushdoorwar.ahaarly.core.billing.PurchaseEvent
import com.piyushdoorwar.ahaarly.core.billing.PurchaseOutcome
import com.piyushdoorwar.ahaarly.core.credits.CreditsSummary
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** BL-18: what the Buy credits page shows in place of the rows, or [ROWS]. */
enum class BuyPagePhase { LOADING_SUMMARY, SUMMARY_FAILED, NOT_OFFERED, LOADING_PRICES, PRICES_TIMED_OUT, PLAY_UNAVAILABLE, NO_ROWS, ROWS }

/** BL-18: the action a row's message offers. */
enum class RowAction { TRY_AGAIN, CHECK_NOW }

/** BL-18: the tapped row's state, shown in that row and announced once. */
sealed interface RowStatus {
    val productId: String

    data class Progress(override val productId: String, val text: String) : RowStatus
    data class Message(override val productId: String, val text: String, val action: RowAction? = null) : RowStatus
    data class Receipt(override val productId: String, val text: String) : RowStatus
}

data class BuyCreditsState(
    val phase: BuyPagePhase = BuyPagePhase.LOADING_SUMMARY,
    val rows: List<PackRow> = emptyList(),
    /** BL-15: the account reference of the summary that built the page. */
    val accountRef: String? = null,
    /** BL-15: the row whose purchase runs; every row and the back gesture are locked meanwhile. */
    val busyProductId: String? = null,
    val status: RowStatus? = null,
    /** BL-14: the Terms acceptance failed, so no sheet opened. */
    val termsError: String? = null,
    /** BL-14: a Terms change while buying clears the box. */
    val termsReset: Int = 0,
    /** LK-21, BL-23: the row that gets focus back after Google Play's sheet closes. */
    val focusProductId: String? = null,
    val focusRequest: Int = 0,
) {
    val locked: Boolean get() = busyProductId != null
}

/**
 * BL-12..BL-20: the Buy credits page. Google Play's sheet, the outbox, the sends and the sync run
 * through the container's billing and purchase sync, which outlive the page; the page only shows
 * what happens to the purchase it started.
 */
class BuyCreditsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val billing = container.billing
    private val _state = MutableStateFlow(BuyCreditsState())
    val state: StateFlow<BuyCreditsState> = _state.asStateFlow()
    private var loadJob: Job? = null
    /** BL-20 RecoverOwned: the purchase is relaunched at most once per tap. */
    private var relaunched = false
    /** The activity of the last tap, for a RecoverOwned relaunch; never kept alive by the page. */
    private var activityRef: WeakReference<Activity>? = null

    init {
        val sync = container.playPurchases
        if (sync != null) {
            viewModelScope.launch { sync.events.collect { onPurchaseEvent(it) } }
            viewModelScope.launch {
                billing.updates.collect { update ->
                    // BL-20: the purchase sheet's own result; a purchase it carried is sent by the sync's events.
                    val busy = _state.value.busyProductId ?: return@collect
                    val sendable = update.purchases.any {
                        it.state == PlayPurchaseState.PURCHASED || it.state == PlayPurchaseState.PENDING
                    }
                    if (update.responseCode == "OK" && sendable) return@collect
                    val outcome = if (update.responseCode == "OK") BillingOutcome.Silent else BillingOutcome.forLaunch(update.responseCode)
                    onSheetOutcome(busy, outcome)
                }
            }
        }
    }

    /**
     * BL-12, BL-18: the page opened. [refreshSummary] refreshes the credits summary and returns it,
     * or null when the refresh failed.
     */
    fun open(refreshSummary: suspend () -> CreditsSummary?) {
        if (_state.value.locked) return
        loadJob?.cancel()
        _state.value = BuyCreditsState(phase = BuyPagePhase.LOADING_SUMMARY, termsReset = _state.value.termsReset)
        loadJob = viewModelScope.launch {
            val summary = refreshSummary()
            if (summary == null) {
                _state.value = _state.value.copy(phase = BuyPagePhase.SUMMARY_FAILED, rows = emptyList())
                return@launch
            }
            val config = PlayBillingConfig.fromPlayBilling(summary.playBilling)
            if (config !is PlayBillingConfig.Available) {
                _state.value = _state.value.copy(phase = BuyPagePhase.NOT_OFFERED, rows = emptyList())
                return@launch
            }
            loadPrices(config)
        }
    }

    /** BL-18: a newer summary that no longer offers packs replaces the rows, unless a purchase runs. */
    fun summaryChanged(summary: CreditsSummary?) {
        if (summary == null || _state.value.locked) return
        val phase = _state.value.phase
        if (phase == BuyPagePhase.LOADING_SUMMARY || phase == BuyPagePhase.SUMMARY_FAILED) return
        if (PlayBillingConfig.fromPlayBilling(summary.playBilling) !is PlayBillingConfig.Available) {
            loadJob?.cancel()
            _state.value = _state.value.copy(phase = BuyPagePhase.NOT_OFFERED, rows = emptyList(), status = null)
        }
    }

    private suspend fun loadPrices(config: PlayBillingConfig.Available) {
        _state.value = _state.value.copy(phase = BuyPagePhase.LOADING_PRICES, rows = emptyList(), accountRef = config.accountRef)
        // BL-18: after 10 seconds without an answer, "Couldn't load prices from Google Play."
        val query = withTimeoutOrNull(PRICES_WAIT_MS) { billing.queryOffers(config.packs.map { it.productId }) }
        val phase = when {
            query == null -> BuyPagePhase.PRICES_TIMED_OUT
            BillingOutcome.forLaunch(query.responseCode) == BillingOutcome.PlayUnavailable -> BuyPagePhase.PLAY_UNAVAILABLE
            BillingOutcome.forLaunch(query.responseCode) != BillingOutcome.Ok -> BuyPagePhase.PRICES_TIMED_OUT
            else -> null
        }
        if (phase != null) {
            _state.value = _state.value.copy(phase = phase, rows = emptyList())
            return
        }
        val rows = PackRows.build(config.packs, query!!.offers)
        _state.value = _state.value.copy(phase = if (rows.isEmpty()) BuyPagePhase.NO_ROWS else BuyPagePhase.ROWS, rows = rows)
    }

    /**
     * BL-14, BL-15: a tapped row. When [acceptTermsVersion] is set the account has not accepted the
     * current Terms: acceptance is recorded first and the sheet opens only after it succeeded.
     */
    fun buy(activity: Activity, row: PackRow, acceptTermsVersion: String?, onTermsAccepted: (String) -> Unit) {
        val current = _state.value
        if (current.locked || current.phase != BuyPagePhase.ROWS) return
        val accountRef = current.accountRef ?: return
        relaunched = false
        activityRef = WeakReference(activity)
        _state.value = current.copy(busyProductId = row.productId, status = null, termsError = null)
        viewModelScope.launch {
            if (acceptTermsVersion != null && !acceptTerms(acceptTermsVersion, onTermsAccepted)) return@launch
            launchSheet(activity, row, accountRef)
        }
    }

    private suspend fun acceptTerms(version: String, onTermsAccepted: (String) -> Unit): Boolean {
        var session: String? = null
        val error = try {
            session = container.sessions.useSaved()
            if (session.isNullOrBlank()) SIGN_IN_FOR_TERMS
            else {
                container.authClient.acceptCreditsTerms(session, version)
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendAuthClient.AuthHttpException) {
            session?.let { container.reportUnauthorizedSession(e.statusCode, it) }
            when {
                e.statusCode == 401 || e.statusCode == 403 -> SIGN_IN_FOR_TERMS
                e.errorCode == "invalid_terms_version" -> {
                    _state.value = _state.value.copy(termsReset = _state.value.termsReset + 1)
                    container.requestCreditsRefresh()
                    TERMS_CHANGED
                }
                else -> TERMS_FAILED
            }
        } catch (_: Exception) {
            TERMS_FAILED
        }
        if (error != null) {
            _state.value = _state.value.copy(busyProductId = null, termsError = error)
            return false
        }
        onTermsAccepted(version)
        return true
    }

    private fun launchSheet(activity: Activity, row: PackRow, accountRef: String) {
        val code = billing.launch(activity, row.productId, row.offerToken, accountRef)
        val outcome = BillingOutcome.forLaunch(code)
        // OK: Google Play's sheet is open; its result arrives through onPurchasesUpdated.
        if (outcome != BillingOutcome.Ok) onSheetOutcome(row.productId, outcome)
    }

    /** BL-20: the result of `launchBillingFlow` or of the purchase sheet, for the tapped row. */
    private fun onSheetOutcome(productId: String, outcome: BillingOutcome) {
        when (outcome) {
            BillingOutcome.Ok -> Unit
            BillingOutcome.Silent -> finish(productId, null)
            BillingOutcome.RecoverOwned -> recoverOwned(productId)
            BillingOutcome.PlayUnavailable -> finish(productId, RowStatus.Message(productId, PlayBillingText.PLAY_UNAVAILABLE, RowAction.TRY_AGAIN))
            // The spec gives RetryShortly only "Try again"; the words are Failed's (spec question).
            BillingOutcome.RetryShortly, BillingOutcome.Failed ->
                finish(productId, RowStatus.Message(productId, PlayBillingText.PLAY_FAILED, RowAction.TRY_AGAIN))
            BillingOutcome.ProductUnavailable -> {
                // BL-20: the row is removed and the products are queried again.
                _state.value = _state.value.copy(
                    busyProductId = null, status = null,
                    rows = _state.value.rows.filterNot { it.productId == productId },
                )
                requery()
            }
        }
    }

    private fun requery() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val summary = container.settings.values.first().cachedCredits ?: return@launch
            val config = PlayBillingConfig.fromPlayBilling(summary.playBilling)
            if (config is PlayBillingConfig.Available) loadPrices(config)
            else _state.value = _state.value.copy(phase = BuyPagePhase.NOT_OFFERED, rows = emptyList())
        }
    }

    /**
     * BL-20 RecoverOwned: "Finishing an earlier purchase", a sync, then one relaunch only when
     * Google Play no longer lists the product as owned; otherwise the earlier purchase's outcome.
     */
    private fun recoverOwned(productId: String) {
        val sync = container.playPurchases ?: return finish(productId, null)
        _state.value = _state.value.copy(busyProductId = productId,
            status = RowStatus.Progress(productId, PlayBillingText.FINISHING_EARLIER))
        viewModelScope.launch {
            val result = sync.sync(waitIfRunning = true)
            val answer = result?.answered?.lastOrNull { it.productId == productId }
            val query = billing.queryPurchases()
            val stillOwned = query.responseCode != "OK" || query.purchases.any { it.productId == productId }
            val row = _state.value.rows.firstOrNull { it.productId == productId }
            val accountRef = _state.value.accountRef
            val activity = activityRef?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
            if (!stillOwned && !relaunched && activity != null && row != null && accountRef != null) {
                relaunched = true
                _state.value = _state.value.copy(status = null)
                launchSheet(activity, row, accountRef)
            } else {
                finish(productId, answer?.let { statusFor(productId, it.state, it.outcome) }
                    ?: RowStatus.Message(productId, PlayBillingText.PLAY_FAILED, RowAction.TRY_AGAIN))
            }
        }
    }

    /** BL-17, BL-18: the purchase being sent, then the server's answer. */
    private fun onPurchaseEvent(event: PurchaseEvent) {
        val busy = _state.value.busyProductId
        // A purchase the page did not start (for example a pending one completing) shows only in its own row.
        if (busy != null && busy != event.productId) return
        if (_state.value.rows.none { it.productId == event.productId } && busy == null) return
        when (event) {
            is PurchaseEvent.Sending -> _state.value = _state.value.copy(busyProductId = event.productId,
                status = RowStatus.Progress(event.productId, PlayBillingText.CONFIRMING))
            is PurchaseEvent.Answered -> finish(event.productId, statusFor(event.productId, event.state, event.outcome))
        }
    }

    private fun statusFor(productId: String, state: PlayPurchaseState, outcome: PurchaseOutcome): RowStatus? = when (outcome) {
        is PurchaseOutcome.Granted -> RowStatus.Receipt(productId, PlayBillingText.receipt(outcome.credits, outcome.expiresAt))
        PurchaseOutcome.Pending -> RowStatus.Message(productId, PlayBillingText.PENDING)
        // BL-18 names RetryLater after a PURCHASED purchase; a pending one keeps the pending words (spec question).
        is PurchaseOutcome.RetryLater -> if (state == PlayPurchaseState.PENDING) RowStatus.Message(productId, PlayBillingText.PENDING)
            else RowStatus.Message(productId, PlayBillingText.PAID_NOT_ADDED, RowAction.CHECK_NOW)
        PurchaseOutcome.OtherAccount -> RowStatus.Message(productId, PlayBillingText.OTHER_ACCOUNT)
        is PurchaseOutcome.Rejected -> RowStatus.Message(productId, PlayBillingText.REJECTED)
        PurchaseOutcome.Cancelled -> RowStatus.Message(productId, PlayBillingText.CANCELLED)
        // GA-03: the session-expired path already ran (the sender reported the 401); the entry stays.
        PurchaseOutcome.SignInNeeded -> null
        PurchaseOutcome.NotAvailableForAccount -> RowStatus.Message(productId, PlayBillingText.NOT_AVAILABLE_FOR_ACCOUNT)
    }

    private fun finish(productId: String, status: RowStatus?) {
        _state.value = _state.value.copy(
            busyProductId = null,
            status = status,
            focusProductId = productId,
            focusRequest = _state.value.focusRequest + 1,
        )
    }

    /** BL-18 **Check now**: sends the kept purchase again (never automatically while the page shows). */
    fun checkNow(productId: String) {
        val sync = container.playPurchases ?: return
        if (_state.value.locked) return
        _state.value = _state.value.copy(busyProductId = productId,
            status = RowStatus.Progress(productId, PlayBillingText.CONFIRMING))
        viewModelScope.launch {
            val answered = sync.resend(productId)
            val last = answered.lastOrNull()
            if (_state.value.busyProductId == productId) {
                finish(productId, last?.let { statusFor(productId, it.state, it.outcome) })
            }
        }
    }

    /** BL-18 **Try again** on a row: the purchase starts again from the tap. */
    fun tryAgain(activity: Activity, row: PackRow, acceptTermsVersion: String?, onTermsAccepted: (String) -> Unit) {
        if (_state.value.locked) return
        _state.value = _state.value.copy(status = null)
        buy(activity, row, acceptTermsVersion, onTermsAccepted)
    }

    fun clearTermsError() {
        if (!_state.value.locked) _state.value = _state.value.copy(termsError = null)
    }

    private companion object {
        const val PRICES_WAIT_MS = 10_000L
        const val SIGN_IN_FOR_TERMS = "Sign in again to buy credits."
        const val TERMS_CHANGED = "The Terms changed. Review and accept the current version before buying."
        const val TERMS_FAILED = "Couldn't record your acceptance of the Terms. Check your connection and try again."
    }
}
