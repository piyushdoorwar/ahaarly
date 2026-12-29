package com.piyushdoorwar.ahaarly.core.credits

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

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
    /** HA-48: vouchers assigned to this account's email, soonest redeem-by first. Never the code. */
    val waitingVouchers: List<WaitingVoucher> = emptyList(),
    /**
     * PI-06: Play Integrity configuration, `{"cloudProjectNumber","aiWaitMs","voucherWaitMs"}` or null.
     * Kept as raw JSON so an unexpected shape never fails the summary; read with `IntegrityConfig.fromIntegrity`.
     */
    val integrity: JsonElement? = null,
    /** HA-33, BL-22: credits owed after a refund or an overdraw, in micro-credits. */
    val debtMicro: Long = 0,
    /**
     * BL-07: `{"accountRef","packs"}` while packs are offered to this account, else null. Kept as raw
     * JSON and read with `PlayBillingConfig.fromPlayBilling` (BL-09).
     */
    val playBilling: JsonElement? = null,
    /** BL-07, BL-21: purchases the server holds as pending; read with `PendingPurchases.fromElement`. */
    val pendingPurchases: JsonElement? = null,
) {
    companion object {
        fun decode(raw: String): CreditsSummary = creditsJson.decodeFromString(raw)
    }
}

/** HA-48: a voucher assigned to the signed-in account's email, ready to redeem with one tap. */
@Serializable
data class WaitingVoucher(
    val id: String,
    val credits: Int,
    val validityDays: Int,
    val redeemBy: String,
    val codeLast4: String = "",
)

/** HA-41 / HA-48: a redemption names either a typed [code] or a waiting voucher's [voucherId], never both. */
@Serializable
data class VoucherRedemptionRequest(
    val code: String? = null,
    val acceptedTermsVersion: String? = null,
    val voucherId: String? = null,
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

/** HA-48: "1 voucher waiting" or "2 vouchers waiting". */
fun waitingVouchersLine(count: Int): String = if (count == 1) "1 voucher waiting" else "$count vouchers waiting"

/** HA-48: "Lasts 60 days after you redeem it. Redeem by 19 Mar 2027." with the date in IST. */
fun waitingVoucherLine(voucher: WaitingVoucher): String {
    val date = runCatching {
        java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)
            .withZone(java.time.ZoneId.of("Asia/Kolkata"))
            .format(java.time.Instant.parse(voucher.redeemBy))
    }.getOrDefault(voucher.redeemBy)
    return "Lasts ${voucher.validityDays} days after you redeem it. Redeem by $date."
}

fun formatCreditAmount(microCredits: Long): String =
    BigDecimal.valueOf(microCredits, 6).setScale(2, RoundingMode.DOWN).toPlainString()

/** Device-local display cache; the session generation rejects responses from a prior sign-in. */
@Serializable
data class CreditsCacheScope(val accountId: String, val generation: String)

@Serializable
data class RememberedCredits(
    val scope: CreditsCacheScope, val summary: CreditsSummary,
    /** UC-27: when the server gave it, for "Last updated"; null in a copy saved by an older version. */
    val savedAt: Long? = null,
) {
    fun forScope(current: CreditsCacheScope?): CreditsSummary? =
        summary.takeIf { current == scope }

    companion object {
        fun from(scope: CreditsCacheScope, summary: CreditsSummary, savedAt: Long? = null) =
            RememberedCredits(scope, summary.copy(recentRequests = emptyList()), savedAt)
    }
}
