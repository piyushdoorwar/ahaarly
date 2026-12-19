package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.credits.CreditsSummary
import com.piyushdoorwar.ahaarly.core.credits.CreditsCacheScope
import com.piyushdoorwar.ahaarly.core.credits.VoucherRedemptionReceipt

data class CreditsLoadState(
    val loading: Boolean = false,
    val summary: CreditsSummary? = null,
    val error: String? = null,
    val scope: CreditsCacheScope? = null,
) {
    fun forScope(current: CreditsCacheScope?, cached: CreditsSummary?): CreditsLoadState =
        if (current == null) CreditsLoadState()
        else if (current != scope) CreditsLoadState(summary = cached, scope = current)
        else copy(summary = summary ?: cached)

    fun refreshing(): CreditsLoadState = copy(loading = true, error = null)

    fun loaded(summary: CreditsSummary): CreditsLoadState =
        CreditsLoadState(summary = summary, scope = scope)

    fun failed(message: String): CreditsLoadState =
        copy(loading = false, error = message)
}

internal fun creditsLoadError(statusCode: Int?): String =
    if (statusCode == 401 || statusCode == 403) {
        "Sign in again to view credits."
    } else {
        "Couldn't load credits. Check your connection and retry."
    }

data class VoucherRedemptionState(
    val code: String = "",
    val submitting: Boolean = false,
    val receipt: VoucherRedemptionReceipt? = null,
    val error: String? = null,
    val termsVersionConflict: Boolean = false,
    val requestId: String = java.util.UUID.randomUUID().toString(),
) {
    fun withCode(value: String): VoucherRedemptionState =
        if (submitting || receipt != null) this
        else copy(
            code = value,
            error = null,
            termsVersionConflict = false,
            requestId = if (value == code) requestId else java.util.UUID.randomUUID().toString(),
        )

    fun started(): VoucherRedemptionState = copy(submitting = true, error = null, termsVersionConflict = false)

    fun succeeded(receipt: VoucherRedemptionReceipt): VoucherRedemptionState =
        copy(code = "", submitting = false, receipt = receipt, error = null, termsVersionConflict = false)

    fun failed(message: String, termsVersionConflict: Boolean = false): VoucherRedemptionState =
        copy(submitting = false, error = message, termsVersionConflict = termsVersionConflict)
}

internal fun voucherRedemptionError(statusCode: Int, errorCode: String?, retryAfterSeconds: Long?): String =
    when {
        statusCode == 401 || statusCode == 403 -> "Sign in again to redeem a voucher."
        statusCode == 429 -> com.piyushdoorwar.ahaarly.core.auth.RateLimitMessage.text(retryAfterSeconds)
        statusCode == 404 -> "Voucher redemption isn't available yet."
        errorCode == "voucher_invalid" -> "This code can't be used"
        errorCode == "service_unavailable" -> "Voucher redemption is unavailable right now."
        else -> "Couldn't redeem the voucher. Your code is still here; retry when online."
    }
