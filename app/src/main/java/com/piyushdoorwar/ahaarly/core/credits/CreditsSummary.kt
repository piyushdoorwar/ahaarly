package com.piyushdoorwar.ahaarly.core.credits

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

private val creditsJson = Json { ignoreUnknownKeys = true }

@Serializable
data class CreditsSummary(
    val balanceCredits: Long,
    /** HA-15: balance after open holds and debt, in micro-credits (NV-12). */
    val balanceMicro: Long? = null,
    val lots: List<CreditLot>,
    val today: DailyCreditUse,
    val approximateCosts: ApproximateCreditCosts,
    val currentTermsVersion: String,
    val termsAccepted: Boolean,
    val recentRequests: List<RecentCreditRequest> = emptyList(),
) {
    companion object {
        fun decode(raw: String): CreditsSummary = creditsJson.decodeFromString(raw)
    }
}

@Serializable
data class VoucherRedemptionRequest(
    val code: String,
    val acceptedTermsVersion: String? = null,
)

@Serializable
data class VoucherRedemptionReceipt(
    val creditsAdded: Int,
    val creditsAddedMicro: Long,
    val expiresAt: String,
    val debtRepaidMicro: Long,
    val balanceMicro: Long,
    val balanceCredits: Long,
    val acceptedTermsVersion: String,
) {
    companion object {
        fun decode(raw: String): VoucherRedemptionReceipt =
            creditsJson.decodeFromString(raw)
    }
}

@Serializable
data class CreditLot(
    val id: String,
    val source: String,
    val remainingMicro: Long,
    val expiresAt: String,
    /** HA-25: the lot's granted amount (NV-12). */
    val initialMicro: Long? = null,
)

@Serializable
data class DailyCreditUse(
    val usedMicro: Long,
    val dailyCapMicro: Long,
    val remainingCapMicro: Long,
    val resetsAt: String,
)

@Serializable
data class ApproximateCreditCosts(
    val available: Boolean,
    val note: String? = null,
    val typedMealMicro: Long? = null,
    val mealPhotoMicro: Long? = null,
    val barcodeWebSearchMicro: Long? = null,
)

@Serializable
data class RecentCreditRequest(
    val requestId: String,
    val anthropicRequestId: String? = null,
    val chargedMicro: Long,
    val status: String,
    val startedAt: String,
)

fun formatCreditAmount(microCredits: Long): String =
    BigDecimal.valueOf(microCredits, 6).setScale(2, RoundingMode.DOWN).toPlainString()

/** Device-local display cache; the session generation rejects responses from a prior sign-in. */
@Serializable
data class CreditsCacheScope(val accountId: String, val generation: String)

@Serializable
data class RememberedCredits(val scope: CreditsCacheScope, val summary: CreditsSummary) {
    fun forScope(current: CreditsCacheScope?): CreditsSummary? =
        summary.takeIf { current == scope }

    companion object {
        fun from(scope: CreditsCacheScope, summary: CreditsSummary) =
            RememberedCredits(scope, summary.copy(recentRequests = emptyList()))
    }
}
