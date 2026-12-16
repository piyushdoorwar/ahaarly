package com.piyushdoorwar.ahaarly.core.credits

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

@Serializable
data class CreditsSummary(
    val balanceCredits: Long,
    val lots: List<CreditLot>,
    val today: DailyCreditUse,
    val approximateCosts: ApproximateCreditCosts,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(raw: String): CreditsSummary = json.decodeFromString(raw)
    }
}

@Serializable
data class CreditLot(
    val id: String,
    val source: String,
    val remainingMicro: Long,
    val expiresAt: String,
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

fun formatCreditAmount(microCredits: Long): String =
    BigDecimal.valueOf(microCredits, 6).setScale(2, RoundingMode.DOWN).toPlainString()
