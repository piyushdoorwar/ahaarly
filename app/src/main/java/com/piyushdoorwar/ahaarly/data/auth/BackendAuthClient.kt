package com.piyushdoorwar.ahaarly.data.auth

import com.piyushdoorwar.ahaarly.AppContainer
import com.piyushdoorwar.ahaarly.core.auth.AuthCodec
import com.piyushdoorwar.ahaarly.core.auth.AuthConfig
import com.piyushdoorwar.ahaarly.core.auth.AuthUrls
import com.piyushdoorwar.ahaarly.core.auth.GoogleSignInResult
import com.piyushdoorwar.ahaarly.core.auth.DeletionNotice
import com.piyushdoorwar.ahaarly.core.auth.DeletionReceipt
import com.piyushdoorwar.ahaarly.core.auth.RemoteUserSummary
import com.piyushdoorwar.ahaarly.core.auth.UpdateProfilePayload
import com.piyushdoorwar.ahaarly.core.barcode.BarcodeProduct
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryPage
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryRequest
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.core.chat.ReplyReportPayload
import com.piyushdoorwar.ahaarly.core.billing.PurchaseOutcome
import com.piyushdoorwar.ahaarly.core.credits.CreditsSummary
import com.piyushdoorwar.ahaarly.core.credits.VoucherRedemptionReceipt
import com.piyushdoorwar.ahaarly.core.credits.VoucherRedemptionRequest
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityAction
import com.piyushdoorwar.ahaarly.core.integrity.IntegrityGate
import com.piyushdoorwar.ahaarly.core.update.AppVersion
import com.piyushdoorwar.ahaarly.core.update.BackendVersionGate
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal suspend fun AppContainer.sendReplyReport(payload: ReplyReportPayload): String? {
    if (!payload.valid()) return "Choose a reason and remove any credentials from the report."
    return try {
        val session = sessions.useSaved() ?: return "Sign in again before sending this report."
        if (payload.containsCredential(session)) return "This report contains your session credential and cannot be sent."
        authClient.submitReplyReport(session, payload)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: BackendAuthClient.AuthHttpException) {
        when (e.statusCode) {
            429 -> e.retryMessage()
            401, 403 -> "Sign in again before sending this report."
            else -> "Couldn't send the report. Your draft is still here; try again."
        }
    } catch (_: Exception) {
        "Couldn't connect. Your report is still here; retry when online."
    }
}

/** GA-05, GA-06: HTTPS client for Ahaarly auth and profile APIs. Never logs tokens or bodies. */
class BackendAuthClient internal constructor(
    private val version: String?,
    private val versionGate: BackendVersionGate,
    private val baseUrl: String,
    private val openConnection: (URL) -> HttpURLConnection,
) {
    constructor(version: String?, versionGate: BackendVersionGate, baseUrl: String = AuthConfig.BASE_URL) :
        this(version, versionGate, baseUrl, { it.openConnection() as HttpURLConnection })
    class AuthHttpException(val statusCode: Int, val errorCode: String?, val deletion: DeletionNotice? = null,
        val retryAfterSeconds: Long? = null, val waitlist: com.piyushdoorwar.ahaarly.core.auth.WaitlistReceipt? = null,
        val currentTermsVersion: String? = null) :
        IOException("HTTP $statusCode") {
        fun retryMessage(): String = com.piyushdoorwar.ahaarly.core.auth.RateLimitMessage.text(retryAfterSeconds)
    }

    /** X-3: request a short-lived single-use nonce before invoking Credential Manager. */
    suspend fun fetchAuthNonce(): String? = withContext(Dispatchers.IO) {
        val body = request(method = "POST", path = "/api/v1/auth/nonce", bearerToken = null, jsonBody = null)
        runCatching { Json.decodeFromString<AuthNonceResponse>(body).nonce }.getOrNull()?.takeIf(String::isNotBlank)
    }

    suspend fun exchangeGoogleIdToken(idToken: String, cancelDeletion: Boolean = false, startNew: Boolean = false,
        reference: String? = null, expectedAccountId: String? = null): GoogleSignInResult = withContext(Dispatchers.IO) {
        val response = request(
            method = "POST",
            path = "/api/v1/auth/google",
            bearerToken = null,
            jsonBody = AuthCodec.encodeGoogleSignIn(idToken, cancelDeletion, startNew, reference, expectedAccountId),
        )
        AuthCodec.decodeGoogleSignIn(response)
    }

    suspend fun requestDeletion(sessionToken: String): DeletionReceipt = withContext(Dispatchers.IO) {
        AuthCodec.decodeDeletionReceipt(request("POST", DELETION_PATH, sessionToken, null))
    }

    suspend fun fetchMe(sessionToken: String): RemoteUserSummary = withContext(Dispatchers.IO) {
        val response = request(
            method = "GET",
            path = "/api/v1/me",
            bearerToken = sessionToken,
            jsonBody = null,
        )
        AuthCodec.decodeUserSummary(response)
    }

    suspend fun fetchCreditsSummary(sessionToken: String): CreditsSummary = withContext(Dispatchers.IO) {
        CreditsSummary.decode(request(
            method = "GET",
            path = "/api/credits",
            bearerToken = sessionToken,
            jsonBody = null,
        ))
    }

    suspend fun redeemVoucher(
        sessionToken: String,
        code: String?,
        acceptedTermsVersion: String?,
        requestId: String? = null,
        voucherId: String? = null,
        integrity: IntegrityGate = IntegrityGate.None,
    ): VoucherRedemptionReceipt = withContext(Dispatchers.IO) {
        // PI-12: with integrity On every redemption carries a UUID Idempotency-Key; a retry passes its own again.
        val key = requestId?.takeIf { it.isNotBlank() }
            ?: if (integrity.enabled) java.util.UUID.randomUUID().toString() else null
        // PI-13 1: the token request starts as soon as the key exists.
        val attempt = integrity.begin(IntegrityAction.VOUCHER_REDEEM, key)
        // HA-48: a waiting voucher is redeemed by its id; the code stays out of the body then.
        val body = Json.encodeToString(VoucherRedemptionRequest(
            code = code.takeIf { voucherId == null },
            acceptedTermsVersion = acceptedTermsVersion,
            voucherId = voucherId,
        ))
        // PI-13, PI-14: waits at most voucherWaitMs; nothing is added while integrity is Off.
        val integrityHeaders = attempt.headers()
        VoucherRedemptionReceipt.decode(request(
            method = "POST",
            path = "/api/credits/vouchers/redeem",
            bearerToken = sessionToken,
            jsonBody = body,
            idempotencyKey = key,
            extraHeaders = integrityHeaders,
        ))
    }

    /** BL-14: records acceptance of the current Terms before a purchase, with the existing endpoint. */
    suspend fun acceptCreditsTerms(sessionToken: String, acceptedTermsVersion: String) = withContext(Dispatchers.IO) {
        val body = kotlinx.serialization.json.buildJsonObject {
            put("acceptedTermsVersion", kotlinx.serialization.json.JsonPrimitive(acceptedTermsVersion))
        }.toString()
        request(method = "POST", path = "/api/credits/terms", bearerToken = sessionToken, jsonBody = body)
        Unit
    }

    /**
     * BL-17: sends one Google Play purchase, with the BL-61 integrity headers and a 30-second
     * timeout, and maps the answer with [PurchaseOutcome.fromResponse]. Never throws for an HTTP or
     * network failure. The token is never logged (BL-24).
     */
    suspend fun sendPlayPurchase(
        sessionToken: String,
        productId: String,
        purchaseToken: String,
        integrity: IntegrityGate = IntegrityGate.None,
    ): PurchaseOutcome = withContext(Dispatchers.IO) {
        // BL-61: the token request starts first, bound to the purchase token; it waits at most purchaseWaitMs.
        val attempt = integrity.beginPurchase(purchaseToken)
        val body = kotlinx.serialization.json.buildJsonObject {
            put("productId", kotlinx.serialization.json.JsonPrimitive(productId))
            put("purchaseToken", kotlinx.serialization.json.JsonPrimitive(purchaseToken))
        }.toString()
        try {
            val integrityHeaders = attempt.headers()
            val answer = request(
                method = "POST",
                path = PLAY_PURCHASES_PATH,
                bearerToken = sessionToken,
                jsonBody = body,
                extraHeaders = integrityHeaders,
                connectTimeoutMs = PLAY_PURCHASE_CONNECT_TIMEOUT_MS,
                readTimeoutMs = PLAY_PURCHASE_READ_TIMEOUT_MS,
            )
            PurchaseOutcome.fromResponse(200, answer)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthHttpException) {
            PurchaseOutcome.fromResponse(e.statusCode, null, e.retryAfterSeconds?.toString())
        } catch (_: Exception) {
            PurchaseOutcome.fromResponse(null, null)
        }
    }

    suspend fun updateProfile(sessionToken: String, update: UpdateProfilePayload): RemoteUserSummary =
        withContext(Dispatchers.IO) {
            val response = request(
                method = "PUT",
                path = "/api/v1/me/profile",
                bearerToken = sessionToken,
                jsonBody = AuthCodec.encodeProfileUpdate(update),
            )
            AuthCodec.decodeUserSummary(response)
        }

    internal suspend fun lookupBarcode(code: String, sessionToken: String): BarcodeProduct =
        withContext(Dispatchers.IO) {
            require(canonicalBarcode(code) == code)
            BarcodeProduct.decode(request("GET", "/api/v1/catalog/products/$code", sessionToken, null), code)
        }

    internal suspend fun discoverCatalog(
        search: CatalogDiscoveryRequest, sessionToken: String,
    ): CatalogDiscoveryPage = withContext(Dispatchers.IO) {
        require(search.query.length <= 200 && search.offset in 0..1_000_000)
        CatalogDiscoveryPage.decode(
            request("POST", "/api/v1/catalog/search", sessionToken, Json.encodeToString(search)), search)
    }

    internal suspend fun recordLocalCatalogMatch(sessionToken: String) = withContext(Dispatchers.IO) {
        request("POST", "/api/v1/catalog/local-match", sessionToken, null)
    }

    internal suspend fun canSeedCatalog(sessionToken: String): Boolean = withContext(Dispatchers.IO) {
        val result = request("GET", "/api/v1/catalog/capabilities", sessionToken, null)
        Json.decodeFromString<CatalogCapabilities>(result).canSeed
    }

    internal suspend fun submitCatalogDraft(
        draft: String,
        sessionToken: String,
        seeding: Boolean = false,
        clientDraftId: String? = null,
    ) =
        withContext(Dispatchers.IO) {
            request("POST", "/api/v1/catalog/drafts", sessionToken, draft, seeding, idempotencyKey = clientDraftId)
        }

    internal suspend fun submitReplyReport(sessionToken: String, payload: ReplyReportPayload) =
        withContext(Dispatchers.IO) {
            require(payload.valid() && !payload.containsCredential(sessionToken)) { "Invalid or credential-containing report" }
            request("POST", "/api/v1/reports", sessionToken, Json.encodeToString(payload))
        }

    suspend fun logout(sessionToken: String) = withContext(Dispatchers.IO) {
        request(
            method = "POST",
            path = LOGOUT_PATH,
            bearerToken = sessionToken,
            jsonBody = null,
        )
    }

    /** GA-13: revokes every session of the account; unlike [logout] the caller waits for the answer. */
    suspend fun logoutEverywhere(sessionToken: String) = withContext(Dispatchers.IO) {
        request(method = "POST", path = LOGOUT_ALL_PATH, bearerToken = sessionToken, jsonBody = null)
    }

    private fun request(
        method: String,
        path: String,
        bearerToken: String?,
        jsonBody: String?,
        seeding: Boolean = false,
        idempotencyKey: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = 15_000,
        readTimeoutMs: Int = 20_000,
    ): String {
        if (path != LOGOUT_PATH && path != LOGOUT_ALL_PATH && path != DELETION_PATH && versionGate.currentRequirement() != null) {
            throw AuthHttpException(UPDATE_REQUIRED, "update_required")
        }
        val fullUrl = baseUrl.trimEnd('/') + path
        if (!AuthUrls.isAllowedApiUrl(fullUrl)) throw IOException("Blocked API host")

        // RL-26: inject the transport in JVM tests, never the production URL allowlist.
        val conn = openConnection(URL(fullUrl)).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            setRequestProperty("User-Agent", "Ahaarly/${version ?: "unknown"}")
            if (version != null) setRequestProperty("X-Ahaarly-Version", version)
            setRequestProperty("Accept", "application/json")
            if (seeding) setRequestProperty("X-Ahaarly-Catalog-Seeding", "1")
            if (!idempotencyKey.isNullOrBlank()) setRequestProperty("Idempotency-Key", idempotencyKey)
            // PI-14: per-request integrity headers; never logged (PI-15).
            extraHeaders.forEach { (name, value) -> setRequestProperty(name, value) }
            if (bearerToken != null) {
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (jsonBody != null) {
                conn.outputStream.use { it.write(jsonBody.encodeToByteArray()) }
            }
            val code = conn.responseCode
            if (code == UPDATE_REQUIRED) {
                val minimum = runCatching {
                    val body = conn.errorStream?.use { it.readBoundedString() } ?: return@runCatching null
                    AppVersion.parse(Json.parseToJsonElement(body).jsonObject["min_supported"]?.jsonPrimitive?.content)
                }.getOrNull()
                versionGate.rejected(minimum)
                throw AuthHttpException(code, "update_required")
            }
            if (code in 200..299) {
                if (code == HttpURLConnection.HTTP_NO_CONTENT) return ""
                return conn.inputStream.use { it.readBoundedString() }
            }
            val errorText = conn.errorStream?.use { it.readBoundedString() }
            val errorCode = AuthCodec.decodeErrorCode(errorText)
            val currentTermsVersion = if (code == HttpURLConnection.HTTP_CONFLICT && errorCode == "terms_required") {
                runCatching {
                    Json.parseToJsonElement(errorText.orEmpty()).jsonObject["currentTermsVersion"]?.jsonPrimitive?.content
                }.getOrNull()
            } else null
            val retryAfter = if (code == 429) com.piyushdoorwar.ahaarly.core.auth.RateLimitMessage
                .seconds(conn.getHeaderField("Retry-After")) else null
            throw AuthHttpException(code, errorCode,
                AuthCodec.decodeDeletionNotice(errorText), retryAfter,
                if (code == 403) AuthCodec.decodeWaitlist(errorText) else null,
                currentTermsVersion)
        } finally {
            conn.disconnect()
        }
    }

    private fun InputStream.readBoundedString(): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            if (out.size() + n > MAX_RESPONSE_BYTES) throw IOException("Response too large")
            out.write(buf, 0, n)
        }
        return out.toByteArray().decodeToString()
    }

    @kotlinx.serialization.Serializable
    private data class AuthNonceResponse(val nonce: String)

    @kotlinx.serialization.Serializable
    private data class CatalogCapabilities(val canSeed: Boolean)

    companion object {
        const val UPDATE_REQUIRED = 426
        private const val LOGOUT_PATH = "/api/v1/auth/logout"
        private const val LOGOUT_ALL_PATH = "/api/v1/auth/logout-all"
        private const val DELETION_PATH = "/api/v1/me/deletion-request"
        private const val PLAY_PURCHASES_PATH = "/api/credits/play/purchases"
        // BL-17: a 30-second timeout for the whole send, split between connecting and reading.
        private const val PLAY_PURCHASE_CONNECT_TIMEOUT_MS = 10_000
        private const val PLAY_PURCHASE_READ_TIMEOUT_MS = 20_000
        private const val MAX_RESPONSE_BYTES = 64 * 1024
    }
}
