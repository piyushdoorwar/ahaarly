package com.piyushdoorwar.ahaarly.cost

import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Spec 46: the pure sums of the cost measurement. Test code only. */

/** USD per million tokens, for one model and one prompt length tier. */
@Serializable
data class Prices(
    val input: Double, val cacheWrite5m: Double, val cacheWrite1h: Double, val cacheRead: Double, val output: Double,
)

@Serializable
data class PriceTable(
    /** USD per 1,000 web searches. */
    val webSearchPer1000: Double,
    /** Keyed by model id; [HAIKU_LONG] holds the prices of a Haiku prompt over 100,000 tokens. */
    val models: Map<String, Prices>,
)

@Serializable
data class RateCardInput(val version: Int, val creditsPerUsd: Int, val webSearchPer1000: Double, val models: Map<String, Prices>)

/** CM-09, CM-11: what the operator records on the day of the run. */
@Serializable
data class CostInput(
    val checkedOn: String,
    val officialPrices: PriceTable,
    val rateCard: RateCardInput,
    val fxInrPerUsd: Double,
    val forexMarkup: Double = 0.03,
    val playFee: Double = 0.15,
    val gstRate: Double = 0.18,
    /** Unrecovered tax on Anthropic's invoice when not GST-registered; registered is 0 (CM-Q1). */
    val invoiceTaxUnregistered: Double = 0.18,
)

const val HAIKU = "claude-haiku-5-5"
const val SONNET = "claude-sonnet-5-5"
const val HAIKU_LONG = "claude-haiku-5-5-long"
const val LONG_PROMPT_TOKENS = 100_000L

data class TokenCounts(
    val input: Long = 0, val cacheWrite5m: Long = 0, val cacheWrite1h: Long = 0, val cacheRead: Long = 0,
    val output: Long = 0, val searches: Long = 0,
) {
    val prompt: Long get() = input + cacheWrite5m + cacheWrite1h + cacheRead
    operator fun plus(o: TokenCounts) = TokenCounts(input + o.input, cacheWrite5m + o.cacheWrite5m,
        cacheWrite1h + o.cacheWrite1h, cacheRead + o.cacheRead, output + o.output, searches + o.searches)
}

enum class CacheState(val key: String) { COLD("cold"), SHARED_WARM("shared_warm"), WARM("warm"), AS_SENT("as_sent") }

/** CM-11: one row of HA-51. */
data class Pack(val id: String, val priceInr: Double, val credits: Int, val validityDays: Int)

object CostMath {
    val packs = listOf(
        Pack("credits_trial_30", 100.0, 30, 30),
        Pack("credits_200", 500.0, 200, 60),
        Pack("credits_500", 1000.0, 500, 90),
    )
    const val MARGIN_FLOOR = 0.30
    const val HIGH_FEE = 0.25
    const val HIGH_FEE_WARNING = 0.15
    const val FIDELITY_HIGH = "1.10"

    fun parseInput(text: String): CostInput = Json.decodeFromString(text)

    /** CM-09: the day's prices must be complete, dated today and equal to the active rate card. */
    fun inputProblems(input: CostInput, today: LocalDate): List<String> = buildList {
        if (input.checkedOn != today.toString()) add("checkedOn is not today ($today): re-read the three pages")
        if (input.officialPrices.webSearchPer1000 != input.rateCard.webSearchPer1000) add("web search price differs from the rate card")
        for (model in listOf(HAIKU, HAIKU_LONG, SONNET)) {
            val official = input.officialPrices.models[model]
            val card = input.rateCard.models[model]
            if (official == null || card == null) add("prices missing for $model")
            else if (official != card) add("$model prices differ from the rate card")
        }
        if (input.rateCard.creditsPerUsd != 100) add("credits per US dollar is not 100")
        if (input.fxInrPerUsd <= 0) add("fxInrPerUsd is missing")
    }

    /** CM-10: one request. The long Haiku prices apply when the whole prompt is over 100,000 tokens. */
    fun usd(model: String, tokens: TokenCounts, table: PriceTable): BigDecimal {
        val key = if (model == HAIKU && tokens.prompt > LONG_PROMPT_TOKENS) HAIKU_LONG else model
        val p = requireNotNull(table.models[key]) { "no price for a served model" }
        fun part(count: Long, price: Double) = BigDecimal.valueOf(count).multiply(BigDecimal.valueOf(price)).movePointLeft(6)
        return part(tokens.input, p.input) + part(tokens.cacheWrite5m, p.cacheWrite5m) +
            part(tokens.cacheWrite1h, p.cacheWrite1h) + part(tokens.cacheRead, p.cacheRead) +
            part(tokens.output, p.output) +
            BigDecimal.valueOf(tokens.searches).multiply(BigDecimal.valueOf(table.webSearchPer1000)).movePointLeft(3)
    }

    /** CM-10: `usd x FX x (1 + forex markup) x (1 + unrecovered tax)`. */
    fun rupees(usd: Double, input: CostInput, registered: Boolean): Double =
        usd * input.fxInrPerUsd * (1 + input.forexMarkup) * (1 + if (registered) 0.0 else input.invoiceTaxUnregistered)

    /** CM-11: `(net - cost) / net` for one credit of a pack. */
    fun margin(pack: Pack, input: CostInput, registered: Boolean, fee: Double = input.playFee): Double {
        val taxShare = if (registered) input.gstRate / (1 + input.gstRate) else 0.0
        val net = pack.priceInr * (1 - fee - taxShare) / pack.credits
        return (net - rupees(0.01, input, registered)) / net
    }

    /** CM-12: every pack on sale at least 30% in both tax cases at the day's Play fee. */
    fun marginPasses(input: CostInput): Boolean =
        packs.all { margin(it, input, false) >= MARGIN_FLOOR && margin(it, input, true) >= MARGIN_FLOOR }

    fun highFeeWarnings(input: CostInput): List<String> = packs.flatMap { pack ->
        listOf(false, true).filter { margin(pack, input, it, HIGH_FEE) < HIGH_FEE_WARNING }
            .map { "${pack.id} margin below 15% at a 25% fee (${if (it) "registered" else "not registered"})" }
    }

    /** CM-13: charged credits between 100% and 110% of `usd x 100`; a credit is 1,000,000 micro-credits. */
    fun faithful(chargedMicro: Long, usd: BigDecimal): Boolean {
        val expected = usd.movePointRight(8)
        val charged = BigDecimal.valueOf(chargedMicro)
        return charged >= expected && charged <= expected.multiply(BigDecimal(FIDELITY_HIGH))
    }

    /**
     * CM-06: the state confirmed from the usage fields of an action's first request. A warm request
     * must read more than the first request of the turn before it, which had to write that part.
     */
    fun cacheMatches(state: CacheState, first: TokenCounts, previousFirst: TokenCounts?): Boolean = when (state) {
        CacheState.COLD -> first.cacheRead == 0L
        CacheState.SHARED_WARM -> first.cacheRead > 0 && first.cacheWrite5m + first.cacheWrite1h > 0
        CacheState.WARM -> first.cacheRead > 0 && previousFirst != null && first.cacheRead > previousFirst.cacheRead
        CacheState.AS_SENT -> true
    }

    fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        require(sorted.isNotEmpty())
        return if (sorted.size % 2 == 1) sorted[sorted.size / 2] else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
    }
}

/** CM-14: reviewed, never failed. Credits are medians of the charged credits. */
data class PackValue(val pack: String, val buys: Map<String, Int>, val daysForReferenceDay: Double?, val needsAcceptance: List<String>)

fun packValues(medianCredits: Map<Pair<String, CacheState>, Double>): List<PackValue> {
    fun of(id: String, state: CacheState) = medianCredits[id to state]
    // A reference day: 3 typed meals (one cold, two warm), 1 cold meal photo, 1 correction.
    val day = listOf(of("S2", CacheState.COLD) to 1, of("S2", CacheState.WARM) to 2,
        of("S4", CacheState.COLD) to 1, of("S3", CacheState.WARM) to 1)
    val dayCredits = if (day.any { it.first == null }) null else day.sumOf { requireNotNull(it.first) * it.second }
    return CostMath.packs.map { pack ->
        val buys = listOf("S1", "S4", "S6").flatMap { id ->
            listOf(CacheState.COLD, CacheState.WARM).mapNotNull { state ->
                of(id, state)?.takeIf { it > 0 }?.let { "$id ${state.key}" to (pack.credits / it).toInt() }
            }
        }.toMap()
        val days = dayCredits?.takeIf { it > 0 }?.let { pack.credits / it }
        val flags = buildList {
            if (pack.credits == 30 && (buys["S4 cold"] ?: Int.MAX_VALUE) < 10) add("30 pack buys fewer than 10 cold meal photos")
            if (pack.credits == 500 && days != null && days < 30) add("a heavy user's reference day spends the 500 pack in under 30 days")
        }
        PackValue(pack.id, buys, days, flags)
    }
}
