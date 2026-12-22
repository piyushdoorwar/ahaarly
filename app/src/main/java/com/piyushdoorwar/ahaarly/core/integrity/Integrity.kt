package com.piyushdoorwar.ahaarly.core.integrity

import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** PI-03: the actions that carry a Play Integrity token, with their wire values. */
enum class IntegrityAction(val wire: String) {
    /** Every hosted AI HTTP request to `POST /api/ai/v1/messages`. */
    AI_REQUEST("ai_request"),
    /** Every voucher redemption, `POST /api/credits/vouchers/redeem`. */
    VOUCHER_REDEEM("voucher_redeem"),
    /** Every Play Billing purchase send, `POST /api/credits/play/purchases` (BL-61). */
    PLAY_PURCHASE("play_purchase"),
}

/** PI-06, PI-07: whether the Play build requests tokens, learned from `GET /api/credits`. */
sealed interface IntegrityConfig {
    data object Off : IntegrityConfig

    data class On(
        val cloudProjectNumber: Long,
        val aiWaitMs: Long,
        val voucherWaitMs: Long,
        /** BL-60: the purchase wait, parsed with the others (PI-07). */
        val purchaseWaitMs: Long = DEFAULT_PURCHASE_WAIT_MS,
    ) : IntegrityConfig {
        /** PI-13 2: the action's wait budget. */
        fun waitMs(action: IntegrityAction): Long = when (action) {
            IntegrityAction.AI_REQUEST -> aiWaitMs
            IntegrityAction.VOUCHER_REDEEM -> voucherWaitMs
            IntegrityAction.PLAY_PURCHASE -> purchaseWaitMs
        }
    }

    companion object {
        const val DEFAULT_AI_WAIT_MS = 800L
        const val DEFAULT_VOUCHER_WAIT_MS = 2_000L
        const val DEFAULT_PURCHASE_WAIT_MS = 2_000L
        const val MIN_WAIT_MS = 100L
        const val MAX_WAIT_MS = 3_000L
        // PI-07: 1 to 18 digits, no sign, first digit not zero, so it always fits a Long.
        private val projectNumber = Regex("^[1-9][0-9]{0,17}$")
        private val parser = Json { ignoreUnknownKeys = true }

        /** PI-07: reads `integrity` from the whole credits summary body. Anything unreadable is [Off]. */
        fun fromSummary(json: String): IntegrityConfig {
            val root = runCatching { parser.parseToJsonElement(json) }.getOrNull() as? JsonObject ?: return Off
            return fromIntegrity(root["integrity"])
        }

        /** PI-07: the `integrity` value itself (missing, `null` or an object). */
        fun fromIntegrity(element: JsonElement?): IntegrityConfig {
            val value = element as? JsonObject ?: return Off
            val number = (value["cloudProjectNumber"] as? JsonPrimitive)
                ?.takeIf { it.isString }?.content
                ?.takeIf { projectNumber.matches(it) }
                ?.toLongOrNull()
                ?: return Off
            return On(
                cloudProjectNumber = number,
                aiWaitMs = wait(value["aiWaitMs"], DEFAULT_AI_WAIT_MS),
                voucherWaitMs = wait(value["voucherWaitMs"], DEFAULT_VOUCHER_WAIT_MS),
                purchaseWaitMs = wait(value["purchaseWaitMs"], DEFAULT_PURCHASE_WAIT_MS),
            )
        }

        /** PI-07: clamped to 100..3,000 ms; missing or not an integer becomes the default. */
        private fun wait(element: JsonElement?, default: Long): Long {
            val primitive = element as? JsonPrimitive ?: return default
            if (primitive.isString) return default
            val whole = primitive.content.toBigIntegerOrNull() ?: return default
            return whole.coerceIn(MIN_WAIT_MS.toBigInteger(), MAX_WAIT_MS.toBigInteger()).toLong()
        }
    }
}

/** PI-12: the value bound into each token, recomputed by the server from the request id. */
object IntegrityRequestHash {
    private const val PREFIX = "ahaarly-integrity-v1"
    private val uuid = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

    /** Lowercase hex SHA-256 of `ahaarly-integrity-v1|<action>|<lowercase uuid>`, or null when not a UUID. */
    fun compute(action: IntegrityAction, requestId: String?): String? {
        if (requestId == null || !uuid.matches(requestId)) return null
        return sha256Hex("$PREFIX|${action.wire}|${requestId.lowercase()}")
    }

    fun isUuid(value: String?): Boolean = value != null && uuid.matches(value)

    /**
     * BL-61: a purchase binds its token, not a UUID: lowercase hex SHA-256 of
     * `ahaarly-integrity-v1|play_purchase|<purchaseToken>` (the token exactly as given), or null for
     * an empty token.
     */
    fun computeForPurchase(purchaseToken: String?): String? {
        if (purchaseToken.isNullOrEmpty()) return null
        return sha256Hex("$PREFIX|${IntegrityAction.PLAY_PURCHASE.wire}|$purchaseToken")
    }

    private fun sha256Hex(input: String): String =
        MessageDigest.getInstance("SHA-256").digest(input.encodeToByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

/** PI-13: the error code sent in `Ahaarly-Integrity-Error`. */
object IntegrityErrorCode {
    const val TIMEOUT = "TIMEOUT"
    const val PROVIDER_NOT_READY = "PROVIDER_NOT_READY"
    const val UNKNOWN = "UNKNOWN"
    const val INTEGRITY_TOKEN_PROVIDER_INVALID = "INTEGRITY_TOKEN_PROVIDER_INVALID"

    private val valid = Regex("^[A-Z0-9_]{1,64}$")

    /** PI-13: a name matching `[A-Z0-9_]{1,64}` passes unchanged; anything else is `UNKNOWN`. */
    fun normalise(raw: String?): String = raw?.takeIf { valid.matches(it) } ?: UNKNOWN

    /** PI-13: prepare errors that count as transient for PI-11; every other one is non-retryable. */
    private val transient = setOf(
        "NETWORK_ERROR", "TOO_MANY_REQUESTS", "GOOGLE_SERVER_UNAVAILABLE", "CLIENT_TRANSIENT_ERROR", "INTERNAL_ERROR",
    )

    fun isTransient(name: String?): Boolean = name in transient

    /**
     * The names of the Play Integrity library's `StandardIntegrityErrorCode` values (Java/Kotlin
     * library, standard requests), repeated here so the mapping stays pure Kotlin. Official
     * reference and error-codes page, read 2026-12-21. An unlisted value gives null (sent as `UNKNOWN`).
     */
    fun nameOf(standardErrorCode: Int): String? = when (standardErrorCode) {
        -1 -> "API_NOT_AVAILABLE"
        -2 -> "PLAY_STORE_NOT_FOUND"
        -3 -> "NETWORK_ERROR"
        -5 -> "APP_NOT_INSTALLED"
        -6 -> "PLAY_SERVICES_NOT_FOUND"
        -7 -> "APP_UID_MISMATCH"
        -8 -> "TOO_MANY_REQUESTS"
        -9 -> "CANNOT_BIND_TO_SERVICE"
        -12 -> "GOOGLE_SERVER_UNAVAILABLE"
        -14 -> "PLAY_STORE_VERSION_OUTDATED"
        -15 -> "PLAY_SERVICES_VERSION_OUTDATED"
        -16 -> "CLOUD_PROJECT_NUMBER_IS_INVALID"
        -17 -> "REQUEST_HASH_TOO_LONG"
        -18 -> "CLIENT_TRANSIENT_ERROR"
        -19 -> INTEGRITY_TOKEN_PROVIDER_INVALID
        -100 -> "INTERNAL_ERROR"
        else -> null
    }
}

/** PI-13, PI-14: what one action ended with. */
sealed interface IntegrityResult {
    data object Off : IntegrityResult
    class Token(val value: String) : IntegrityResult {
        // PI-15: the token never reaches a log line through toString.
        override fun toString(): String = "Token(...)"
    }
    data class Error(val code: String) : IntegrityResult
}

/** PI-14: the headers one action adds. */
object IntegrityHeaders {
    const val TOKEN = "Ahaarly-Integrity-Token"
    const val ERROR = "Ahaarly-Integrity-Error"
    const val MS = "Ahaarly-Integrity-Ms"
    const val MAX_WAITED_MS = 60_000L

    fun of(result: IntegrityResult, waitedMs: Long): Map<String, String> {
        val ms = waitedMs.coerceIn(0, MAX_WAITED_MS).toString()
        return when (result) {
            IntegrityResult.Off -> emptyMap()
            is IntegrityResult.Token -> linkedMapOf(TOKEN to result.value, MS to ms)
            is IntegrityResult.Error -> linkedMapOf(ERROR to IntegrityErrorCode.normalise(result.code), MS to ms)
        }
    }
}
