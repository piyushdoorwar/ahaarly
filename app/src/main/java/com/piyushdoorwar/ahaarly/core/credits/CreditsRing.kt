package com.piyushdoorwar.ahaarly.core.credits

/** NV-12: what the chat header's credits ring shows. */
enum class CreditsRingState { Unknown, None, Low, Ok }

data class CreditsRing(val state: CreditsRingState, val percent: Int?, val label: String)

/**
 * NV-12: the share of credits left is the balance (after holds and debt) over the granted total
 * of the unexpired lots that still hold credit, rounded down and kept between 0 and 100. A spent
 * lot drops out once it is empty, so a new voucher reads 100. Colour never carries the state
 * alone; [CreditsRing.label] does.
 */
fun creditsRing(summary: CreditsSummary?): CreditsRing {
    if (summary == null) return CreditsRing(CreditsRingState.Unknown, null, "Credits, not loaded. Open Credits")
    val balance = summary.balanceMicro ?: (summary.balanceCredits * 1_000_000L)
    val granted = summary.lots.filter { it.remainingMicro > 0 }
        .sumOf { it.initialMicro ?: it.remainingMicro }
    val percent = if (granted > 0 && balance > 0) (balance * 100 / granted).coerceIn(0L, 100L).toInt() else 0
    return when {
        percent <= 0 -> CreditsRing(CreditsRingState.None, 0, "Credits: none left. Open Credits")
        percent <= 10 -> CreditsRing(CreditsRingState.Low, percent, "Credits: $percent% left, running low. Open Credits")
        else -> CreditsRing(CreditsRingState.Ok, percent, "Credits: $percent% left. Open Credits")
    }
}
