package com.piyushdoorwar.ahaarly.core.billing

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val billingJson = Json { ignoreUnknownKeys = true }

private fun parseObject(json: String?): JsonObject? =
    json?.let { runCatching { billingJson.parseToJsonElement(it) }.getOrNull() } as? JsonObject

/** A JSON string value, or null for anything else (numbers, booleans, null, objects). */
private fun JsonElement?.stringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** A JSON whole number (not a string, not a fraction), or null. */
private fun JsonElement?.wholeOrNull(): Long? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toLongOrNull()

/** BL-06, BL-07: one credit pack the server sells, as the credits summary lists it. Prices are Google Play's. */
data class CreditPack(val productId: String, val credits: Int, val validityDays: Int)

/** BL-07, BL-09: what the app may sell, learned from `GET /api/credits`. */
sealed interface PlayBillingConfig {
    data object Unavailable : PlayBillingConfig

    data class Available(val accountRef: String, val packs: List<CreditPack>) : PlayBillingConfig

    companion object {
        /** BL-06: a product id. */
        val PRODUCT_ID = Regex("^[a-z0-9][a-z0-9_.]{0,63}$")
        // BL-09: the obfuscated account id Google Play accepts (at most 64 characters).
        private val ACCOUNT_REF = Regex("^[A-Za-z0-9_-]{1,64}$")
        const val MIN_CREDITS = 1L
        const val MAX_CREDITS = 10_000L
        const val MIN_VALIDITY_DAYS = 1L
        const val MAX_VALIDITY_DAYS = 365L

        /** BL-09: reads `playBilling` from the whole credits summary body. Anything unreadable is [Unavailable]. */
        fun fromSummary(json: String): PlayBillingConfig = fromPlayBilling(parseObject(json)?.get("playBilling"))

        /** BL-09: the `playBilling` value itself (missing, `null` or an object). */
        fun fromPlayBilling(element: JsonElement?): PlayBillingConfig {
            val value = element as? JsonObject ?: return Unavailable
            val accountRef = value["accountRef"].stringOrNull()?.takeIf { ACCOUNT_REF.matches(it) } ?: return Unavailable
            val packs = mutableListOf<CreditPack>()
            (value["packs"] as? JsonArray).orEmpty().forEach { entry ->
                val pack = entry as? JsonObject ?: return@forEach
                val productId = pack["productId"].stringOrNull()?.takeIf { PRODUCT_ID.matches(it) } ?: return@forEach
                val credits = pack["credits"].wholeOrNull()?.takeIf { it in MIN_CREDITS..MAX_CREDITS } ?: return@forEach
                val days = pack["validityDays"].wholeOrNull()?.takeIf { it in MIN_VALIDITY_DAYS..MAX_VALIDITY_DAYS } ?: return@forEach
                // BL-09: a repeated product id keeps the first.
                if (packs.none { it.productId == productId }) packs += CreditPack(productId, credits.toInt(), days.toInt())
            }
            return if (packs.isEmpty()) Unavailable else Available(accountRef, packs)
        }
    }
}

/** BL-07, BL-21: a purchase the server holds as `pending`, oldest first. */
data class PendingPurchase(val productId: String, val since: Instant)

object PendingPurchases {
    /** BL-09: `pendingPurchases` from the whole summary body; invalid entries are dropped. */
    fun fromSummary(json: String): List<PendingPurchase> = fromElement(parseObject(json)?.get("pendingPurchases"))

    /** BL-09: the `pendingPurchases` value itself; anything that is not a list is empty. */
    fun fromElement(element: JsonElement?): List<PendingPurchase> =
        (element as? JsonArray).orEmpty().mapNotNull { entry ->
            val value = entry as? JsonObject ?: return@mapNotNull null
            val productId = value["productId"].stringOrNull()?.takeIf { PlayBillingConfig.PRODUCT_ID.matches(it) }
                ?: return@mapNotNull null
            val since = value["since"].stringOrNull()?.let { runCatching { Instant.parse(it) }.getOrNull() }
                ?: return@mapNotNull null
            PendingPurchase(productId, since)
        }
}

/** BL-13: a product's first one-time purchase offer as Google Play returned it. */
data class PlayOffer(val productId: String, val formattedPrice: String, val offerToken: String)

/** BL-12, BL-13: one row of the Buy credits page. */
data class PackRow(
    val productId: String,
    val credits: Int,
    val title: String,
    val validityLine: String,
    val formattedPrice: String,
    val offerToken: String,
) {
    /** BL-12: the whole row is one button, "200 credits, use within 60 days, ₹500.00. Buy." */
    val accessibilityLabel: String
        get() = "$title, ${validityLine.replaceFirstChar { it.lowercase() }}, $formattedPrice. Buy."
}

object PackRows {
    /**
     * BL-13: one row per product id present both in the summary's packs and in Google Play's answer
     * with a non-blank price and offer token, ordered by credits, then product id. A product Google
     * did not return is left out, so a price only ever comes from Google Play (BL-12).
     */
    fun build(serverPacks: List<CreditPack>, playOffers: List<PlayOffer>): List<PackRow> {
        val offers = linkedMapOf<String, PlayOffer>()
        playOffers.forEach { offers.putIfAbsent(it.productId, it) }
        val seen = mutableSetOf<String>()
        return serverPacks.mapNotNull { pack ->
            if (!seen.add(pack.productId)) return@mapNotNull null
            val offer = offers[pack.productId] ?: return@mapNotNull null
            if (offer.formattedPrice.isBlank() || offer.offerToken.isBlank()) return@mapNotNull null
            PackRow(
                productId = pack.productId,
                credits = pack.credits,
                title = PlayBillingText.credits(pack.credits.toLong()),
                validityLine = PlayBillingText.validity(pack.validityDays),
                formattedPrice = offer.formattedPrice,
                offerToken = offer.offerToken,
            )
        }.sortedWith(compareBy<PackRow> { it.credits }.thenBy { it.productId })
    }
}

/** BL-17: the server's answer to one purchase send, and what it does to the outbox entry. */
sealed interface PurchaseOutcome {
    /** True when the outbox entry is removed (a final answer); false when it is kept for a resend. */
    val final: Boolean

    /** The value kept as the outbox entry's last outcome. */
    val kind: String

    data class Granted(val credits: Long, val expiresAt: String) : PurchaseOutcome {
        override val final = true
        override val kind = "granted"
    }

    data object Pending : PurchaseOutcome {
        override val final = false
        override val kind = PENDING
    }

    data object Cancelled : PurchaseOutcome {
        override val final = true
        override val kind = "cancelled"
    }

    data object OtherAccount : PurchaseOutcome {
        override val final = true
        override val kind = "other_account"
    }

    data class Rejected(val reason: String) : PurchaseOutcome {
        override val final = true
        override val kind = "rejected"
    }

    /** [afterSeconds] is set only for a 429 (its `Retry-After`, else 60). */
    data class RetryLater(val afterSeconds: Long? = null) : PurchaseOutcome {
        override val final = false
        override val kind = "retry_later"
    }

    data object SignInNeeded : PurchaseOutcome {
        override val final = false
        override val kind = "sign_in_needed"
    }

    data object NotAvailableForAccount : PurchaseOutcome {
        override val final = false
        override val kind = "not_available_for_account"
    }

    companion object {
        const val PENDING = "pending"
        const val DEFAULT_RETRY_AFTER_SECONDS = 60L

        /**
         * BL-17: [httpStatus] null means no answer (network failure or timeout). [retryAfter] is the
         * raw `Retry-After` header, read only for a 429.
         */
        fun fromResponse(httpStatus: Int?, body: String?, retryAfter: String? = null): PurchaseOutcome = when (httpStatus) {
            null -> RetryLater()
            200 -> fromBody(body)
            400 -> Rejected("invalid_request")
            401 -> SignInNeeded
            403 -> NotAvailableForAccount
            429 -> RetryLater(retryAfter?.trim()?.toLongOrNull()?.takeIf { it >= 0 } ?: DEFAULT_RETRY_AFTER_SECONDS)
            // 503, other 5xx, and any status the table does not name keep the entry: a paid purchase is never lost.
            else -> RetryLater()
        }

        private fun fromBody(body: String?): PurchaseOutcome {
            val value = parseObject(body) ?: return RetryLater()
            return when (value["status"].stringOrNull()) {
                "granted" -> {
                    val credits = value["credits"].wholeOrNull()?.takeIf { it > 0 } ?: return RetryLater()
                    val expiresAt = value["expiresAt"].stringOrNull()
                        ?.takeIf { runCatching { Instant.parse(it) }.isSuccess } ?: return RetryLater()
                    Granted(credits, expiresAt)
                }
                "pending" -> Pending
                "cancelled" -> Cancelled
                "other_account" -> OtherAccount
                "rejected" -> Rejected(value["reason"].stringOrNull()?.takeIf { it.isNotBlank() } ?: "unknown")
                else -> RetryLater()
            }
        }
    }
}

/** BL-20: what the app does with a Google Play `BillingResponseCode`, passed by its constant name. */
enum class BillingOutcome {
    Ok, Silent, RecoverOwned, PlayUnavailable, RetryShortly, ProductUnavailable, Failed;

    companion object {
        fun forLaunch(name: String?): BillingOutcome = when (name) {
            "OK" -> Ok
            "USER_CANCELED" -> Silent
            "ITEM_ALREADY_OWNED" -> RecoverOwned
            "BILLING_UNAVAILABLE", "FEATURE_NOT_SUPPORTED" -> PlayUnavailable
            "SERVICE_UNAVAILABLE", "SERVICE_DISCONNECTED", "NETWORK_ERROR", "ERROR", "SERVICE_TIMEOUT" -> RetryShortly
            "ITEM_UNAVAILABLE" -> ProductUnavailable
            else -> Failed
        }
    }
}

/**
 * BL-20: the names of the Play Billing Library's `BillingClient.BillingResponseCode` values,
 * repeated here so the mapping stays pure Kotlin (official reference page, read 2026-12-21).
 * An unlisted value gives null, which [BillingOutcome.forLaunch] treats as `Failed`.
 */
object BillingResponseNames {
    fun of(code: Int): String? = when (code) {
        0 -> "OK"
        1 -> "USER_CANCELED"
        2 -> "SERVICE_UNAVAILABLE"
        3 -> "BILLING_UNAVAILABLE"
        4 -> "ITEM_UNAVAILABLE"
        5 -> "DEVELOPER_ERROR"
        6 -> "ERROR"
        7 -> "ITEM_ALREADY_OWNED"
        8 -> "ITEM_NOT_OWNED"
        12 -> "NETWORK_ERROR"
        -1 -> "SERVICE_DISCONNECTED"
        -2 -> "FEATURE_NOT_SUPPORTED"
        -3 -> "SERVICE_TIMEOUT"
        else -> null
    }
}

/** BL-16, BL-19: a purchase's state as Google Play reports it. */
enum class PlayPurchaseState { PURCHASED, PENDING, OTHER }

/** BL-16: one purchase Google Play returned. The token never reaches a log line through toString (BL-24). */
class PlayPurchase(val purchaseToken: String, val productId: String, val state: PlayPurchaseState) {
    override fun equals(other: Any?): Boolean = other is PlayPurchase && other.purchaseToken == purchaseToken &&
        other.productId == productId && other.state == state
    override fun hashCode(): Int = (purchaseToken.hashCode() * 31 + productId.hashCode()) * 31 + state.hashCode()
    override fun toString(): String = "PlayPurchase($productId, $state)"
}

/** BL-16: one outbox entry. Nothing else is kept; the token never reaches a log line (BL-24). */
class OutboxEntry(
    val purchaseToken: String,
    val productId: String,
    val firstSeen: Instant,
    val lastSent: Instant? = null,
    val lastOutcome: String? = null,
) {
    fun sent(at: Instant, outcome: PurchaseOutcome): OutboxEntry =
        OutboxEntry(purchaseToken, productId, firstSeen, at, outcome.kind)

    override fun equals(other: Any?): Boolean = other is OutboxEntry && other.purchaseToken == purchaseToken &&
        other.productId == productId && other.firstSeen == firstSeen && other.lastSent == lastSent &&
        other.lastOutcome == lastOutcome
    override fun hashCode(): Int = listOf(purchaseToken, productId, firstSeen, lastSent, lastOutcome).hashCode()
    override fun toString(): String = "OutboxEntry($productId, firstSeen=$firstSeen, lastSent=$lastSent, $lastOutcome)"
}

/**
 * BL-19: what one purchase sync does. [add] are Google Play purchases missing from the outbox
 * (written before anything is sent, BL-16), [send] the entries to send now, one at a time and in
 * this order, and [drop] the entries removed without a send.
 */
data class PurchaseSyncPlan(val add: List<OutboxEntry>, val send: List<OutboxEntry>, val drop: List<OutboxEntry>) {
    companion object {
        const val MAX_SENDS = 10
        val RESEND_GAP: java.time.Duration = java.time.Duration.ofSeconds(60)
        val PENDING_GAP: java.time.Duration = java.time.Duration.ofMinutes(15)
        val MAX_AGE: java.time.Duration = java.time.Duration.ofDays(14)

        fun plan(now: Instant, playPurchases: List<PlayPurchase>, outbox: List<OutboxEntry>): PurchaseSyncPlan {
            val held = linkedMapOf<String, OutboxEntry>()
            outbox.forEach { held.putIfAbsent(it.purchaseToken, it) }
            val listedByPlay = playPurchases.mapTo(mutableSetOf()) { it.purchaseToken }
            // Rule 2: entries first seen 14 days ago or more are dropped and not sent.
            val drop = held.values.filter { !it.firstSeen.plus(MAX_AGE).isAfter(now) }
            val dropped = drop.mapTo(mutableSetOf()) { it.purchaseToken }
            val add = mutableListOf<OutboxEntry>()
            val candidates = linkedMapOf<String, OutboxEntry>()
            // Rule 1: every Play purchase PURCHASED or PENDING (added when missing) ...
            playPurchases.filter { it.state == PlayPurchaseState.PURCHASED || it.state == PlayPurchaseState.PENDING }
                .forEach { purchase ->
                    if (purchase.purchaseToken in candidates || purchase.purchaseToken in dropped) return@forEach
                    val entry = held[purchase.purchaseToken] ?: OutboxEntry(purchase.purchaseToken, purchase.productId, now)
                        .also { add += it }
                    candidates[purchase.purchaseToken] = entry
                }
            // ... and every outbox entry Google Play did not list.
            held.values.filter { it.purchaseToken !in listedByPlay && it.purchaseToken !in dropped }
                .forEach { candidates.putIfAbsent(it.purchaseToken, it) }
            val send = candidates.values.filter { entry ->
                val last = entry.lastSent ?: return@filter true
                // Rule 3: sent less than 60 seconds ago.
                if (last.plus(RESEND_GAP).isAfter(now)) return@filter false
                // Rule 4: answered Pending less than 15 minutes ago.
                !(entry.lastOutcome == PurchaseOutcome.PENDING && last.plus(PENDING_GAP).isAfter(now))
            }.sortedWith(compareBy<OutboxEntry> { it.firstSeen }.thenBy { it.purchaseToken })
                .take(MAX_SENDS) // Rule 5.
            return PurchaseSyncPlan(add, send, drop)
        }
    }
}

/** BL-16: the outbox as kept in the app's private, non-backed-up storage. */
object PurchaseOutboxCodec {
    fun encode(entries: List<OutboxEntry>): String = JsonArray(entries.map { entry ->
        JsonObject(buildMap {
            put("purchaseToken", JsonPrimitive(entry.purchaseToken))
            put("productId", JsonPrimitive(entry.productId))
            put("firstSeen", JsonPrimitive(entry.firstSeen.toEpochMilli()))
            entry.lastSent?.let { put("lastSent", JsonPrimitive(it.toEpochMilli())) }
            entry.lastOutcome?.let { put("lastOutcome", JsonPrimitive(it)) }
        })
    }).toString()

    /** Anything unreadable is an empty outbox; an unreadable entry is skipped. */
    fun decode(raw: String?): List<OutboxEntry> {
        val list = raw?.let { runCatching { billingJson.parseToJsonElement(it) }.getOrNull() } as? JsonArray ?: return emptyList()
        return list.mapNotNull { element ->
            val value = element as? JsonObject ?: return@mapNotNull null
            val token = value["purchaseToken"].stringOrNull()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val productId = value["productId"].stringOrNull() ?: return@mapNotNull null
            val firstSeen = value["firstSeen"].wholeOrNull()?.let(Instant::ofEpochMilli) ?: return@mapNotNull null
            OutboxEntry(token, productId, firstSeen, value["lastSent"].wholeOrNull()?.let(Instant::ofEpochMilli),
                value["lastOutcome"].stringOrNull())
        }
    }
}

/** BL-12, BL-13, BL-18, BL-21, BL-22: the words of Buy credits, exactly as the spec gives them. */
object PlayBillingText {
    private val IST: ZoneId = ZoneId.of("Asia/Kolkata")
    private val longDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).withZone(IST)
    private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).withZone(IST)

    const val PAGE_TITLE = "Buy credits"
    const val PAID_THROUGH = "Paid through Google Play. Credits have no cash value and can't be refunded except as Google Play or the law requires."
    const val HOW_CREDITS_WORK = "How credits work"
    const val TERMS_REASON = "Accept the updated Terms of Service to buy credits."
    const val LOADING_PRICES = "Loading prices from Google Play"
    const val PRICES_TIMED_OUT = "Couldn't load prices from Google Play."
    const val SUMMARY_FAILED = "Can't reach Ahaarly right now. Check your connection and try again."
    const val NOT_OFFERED = "Buying credits isn't available right now. You can still redeem a voucher."
    const val PLAY_UNAVAILABLE = "Google Play can't take payments on this phone right now. Check that you're signed in to Google Play and it's up to date."
    const val NO_PACKS = "No credit packs are available right now."
    const val CONFIRMING = "Confirming your purchase"
    const val PENDING = "Payment pending. Credits are added when Google Play confirms the payment. You can leave this screen."
    const val PAID_NOT_ADDED = "Google Play took your payment. Ahaarly will add your credits as soon as it can be reached, usually within a few minutes."
    const val OTHER_ACCOUNT = "This purchase was made on another Ahaarly account, and its credits were added there."
    const val REJECTED = "These credits couldn't be added. If you were charged, Google Play refunds a purchase that isn't completed after 3 days."
    const val CANCELLED = "Google Play cancelled this payment, so no credits were added."
    const val NOT_AVAILABLE_FOR_ACCOUNT = "Purchases aren't available for this account."
    const val FINISHING_EARLIER = "Finishing an earlier purchase"
    const val PLAY_FAILED = "Something went wrong with Google Play. Try again."
    const val TRY_AGAIN = "Try again"
    const val CHECK_NOW = "Check now"
    const val REDEEM_VOUCHER = "Redeem voucher"
    const val PAYMENT_PENDING_SECTION = "Payment pending"

    /** BL-13: "1 credit" or "N credits", with a comma for thousands. */
    fun credits(count: Long): String = if (count == 1L) "1 credit" else String.format(Locale.ENGLISH, "%,d credits", count)

    /** BL-13: "Use within 1 day" or "Use within N days". */
    fun validity(days: Int): String = if (days == 1) "Use within 1 day" else "Use within $days days"

    /** BL-18: "200 credits added. Use by 19 Feb 2027." with the expiry date in IST. */
    fun receipt(credits: Long, expiresAt: String): String {
        val date = runCatching { longDate.format(Instant.parse(expiresAt)) }.getOrDefault(expiresAt)
        return "${credits(credits)} added. Use by $date."
    }

    /** BL-21: the row title, from the pack table, or the product id when unknown. */
    fun pendingTitle(productId: String, packs: List<CreditPack>): String =
        packs.firstOrNull { it.productId == productId }?.let { credits(it.credits.toLong()) } ?: productId

    /** BL-21: "Waiting for Google Play to confirm the payment since 21 Dec" (IST). */
    fun pendingSince(since: Instant): String = "Waiting for Google Play to confirm the payment since ${shortDate.format(since)}"

    /** BL-22: "150 credits owed. New credits repay this first." in whole credits, rounded up; null below one credit. */
    fun owedLine(debtMicro: Long): String? {
        if (debtMicro < MICRO_PER_CREDIT) return null
        // Round up without overflowing near Long.MAX_VALUE.
        val whole = debtMicro / MICRO_PER_CREDIT + if (debtMicro % MICRO_PER_CREDIT == 0L) 0 else 1
        return "${credits(whole)} owed. New credits repay this first."
    }

    private const val MICRO_PER_CREDIT = 1_000_000L
}
