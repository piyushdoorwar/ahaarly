package com.piyushdoorwar.ahaarly.data.auth

import com.piyushdoorwar.ahaarly.core.auth.AuthConfig
import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import com.piyushdoorwar.ahaarly.core.auth.UpdateProfilePayload
import com.piyushdoorwar.ahaarly.core.auth.RemoteProfilePayload
import com.piyushdoorwar.ahaarly.core.chat.ReplyReportPayload
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDraftSubmission
import com.piyushdoorwar.ahaarly.core.barcode.BarcodeProduct
import kotlinx.serialization.json.int
import com.piyushdoorwar.ahaarly.core.update.BackendVersionGate
import com.piyushdoorwar.ahaarly.data.catalog.shouldRetryCatalogDraft
import com.piyushdoorwar.ahaarly.data.catalog.CatalogDraftAttempt
import com.piyushdoorwar.ahaarly.data.catalog.runCatalogDraftAttempt
import com.piyushdoorwar.ahaarly.core.barcode.CatalogShareDecision
import com.piyushdoorwar.ahaarly.core.barcode.catalogShareDecision
import java.util.concurrent.atomic.AtomicBoolean
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** RL-26: real loopback HTTP; the production HTTPS origin guard is still exercised. */
class BackendAuthClientHttpTest {
    private data class Response(val status: Int, val body: String = "", val retryAfter: String? = null)
    private data class Request(val method: String, val path: String, val authorization: String?, val body: String,
        val headers: Map<String, String> = emptyMap())
    private val replies = LinkedBlockingQueue<Response>()
    private val requests = LinkedBlockingQueue<Request>()
    private lateinit var server: HttpServer
    private lateinit var client: BackendAuthClient
    private val disconnectNext = AtomicBoolean(false)

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            try {
                requests.add(Request(exchange.requestMethod, exchange.requestURI.path,
                    exchange.requestHeaders.getFirst("Authorization"),
                    exchange.requestBody.use { it.readBytes().decodeToString() },
                    listOf("Idempotency-Key", "Ahaarly-Integrity-Token", "Ahaarly-Integrity-Error", "Ahaarly-Integrity-Ms")
                        .mapNotNull { name -> exchange.requestHeaders.getFirst(name)?.let { name to it } }.toMap()))
                val response = replies.poll() ?: Response(500)
                response.retryAfter?.let { exchange.responseHeaders.set("Retry-After", it) }
                val bytes = response.body.encodeToByteArray()
                exchange.responseHeaders.set("Content-Type", "application/json")
                exchange.sendResponseHeaders(response.status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) exchange.responseBody.use { it.write(bytes) }
            } finally { exchange.close() }
        }
        server.start()
        client = BackendAuthClient("1.2.3", BackendVersionGate("1.2.3"), AuthConfig.BASE_URL) { url ->
            if (disconnectNext.getAndSet(false)) throw IOException("Invented network outage")
            URL("http://127.0.0.1:${server.address.port}${url.file}").openConnection() as HttpURLConnection
        }
    }

    @After fun stop() { server.stop(0) }

    private fun request(): Request = checkNotNull(requests.poll(2, TimeUnit.SECONDS))
    private suspend fun failure(block: suspend () -> Unit): BackendAuthClient.AuthHttpException {
        try { block() } catch (e: BackendAuthClient.AuthHttpException) { return e }
        error("Expected HTTP error")
    }

    private val user = """{"id":"invented-account","email":"example@example.invalid","displayName":"Example"}"""
    private val session = "invented-session-value"

    @Test fun `GA-L2a RSI-05 malformed lost receipt requires verification without repeat POST`() = runBlocking {
        var marked = false
        var clears = 0
        // The server saw the POST and sent success, but the receipt body is incomplete.
        replies.add(Response(200, """{"reference":"invented-reference"}"""))
        val result = com.piyushdoorwar.ahaarly.ui.auth.submitDeletionWithRecovery(
            markPending = { marked = true },
            clearRejected = { clears++; marked = false },
            submit = { client.requestDeletion(session) },
        )
        assertEquals(com.piyushdoorwar.ahaarly.ui.auth.DeletionSubmission.Verify, result)
        assertTrue(marked)
        assertEquals(0, clears)
        assertEquals("/api/v1/me/deletion-request", request().path)
        assertTrue(requests.isEmpty())
        // Verify through the existing Google sign-in contract, with no cancellation intent.
        replies.add(Response(403, """{"error":"deletion_pending","reference":"invented-reference"}"""))
        assertEquals("invented-reference", failure {
            client.exchangeGoogleIdToken("invented-google-value")
        }.deletion?.reference)
        val verified = request()
        assertEquals("/api/v1/auth/google", verified.path)
        assertNull(verified.authorization)
        assertTrue(requests.isEmpty())
    }

    @Test fun `RL-26 GA-01 GA-02 sign in sends only the ID token and decodes response`() = runBlocking {
        replies.add(Response(200, """{"sessionToken":"invented-session-value","expiresAt":"2027-01-01","isNewUser":true,"user":$user}"""))
        val result = client.exchangeGoogleIdToken("invented-google-value")
        assertEquals(session, result.sessionToken)
        assertTrue(result.isNewUser)
        val sent = request()
        assertEquals("POST", sent.method)
        assertEquals("/api/v1/auth/google", sent.path)
        assertNull(sent.authorization)
        assertEquals("invented-google-value", Json.parseToJsonElement(sent.body).jsonObject.getValue("idToken").jsonPrimitive.content)
    }

    @Test fun `RL-26 GA-03 GA-10 GA-L6 GA-L7 decodes authoritative account errors`() = runBlocking {
        replies.add(Response(401, """{"error":"session_expired"}"""))
        val expired = failure { client.fetchMe(session) }
        assertTrue(AuthPolicy.isAuthoritativeSignOutStatus(expired.statusCode))
        assertEquals("Bearer $session", request().authorization)
        replies.add(Response(403, """{"error":"waitlisted","accountId":"00000000-0000-0000-0000-000000000001","position":4}"""))
        assertEquals(4, failure { client.exchangeGoogleIdToken("invented-google-value") }.waitlist?.position)
        request()
        for (code in listOf("deletion_pending", "account_deleted")) {
            replies.add(Response(403, """{"error":"$code","reference":"invented-reference"}"""))
            assertEquals(code, failure { client.fetchMe(session) }.deletion?.error)
            request()
        }
    }

    @Test fun `RL-26 GA-L1 GA-L2 profile deletion and logout use the correct HTTP contract`() = runBlocking {
        replies.add(Response(200, user))
        assertEquals("invented-account", client.fetchMe(session).id)
        assertEquals("/api/v1/me", request().path)
        replies.add(Response(200, user))
        client.updateProfile(session, UpdateProfilePayload(displayName = "Example"))
        val update = request()
        assertEquals("PUT", update.method)
        assertEquals("/api/v1/me/profile", update.path)
        assertEquals("Example", Json.parseToJsonElement(update.body).jsonObject.getValue("displayName").jsonPrimitive.content)
        replies.add(Response(200, """{"reference":"invented-reference","requestedAt":"2026-12-12"}"""))
        assertEquals("invented-reference", client.requestDeletion(session).reference)
        assertEquals("/api/v1/me/deletion-request", request().path)
        replies.add(Response(204))
        client.logout(session)
        assertEquals("/api/v1/auth/logout", request().path)
        // GA-13: a refusal or a server error reaches the caller, so the app never claims a sign-out.
        replies.add(Response(204))
        client.logoutEverywhere(session)
        assertEquals("/api/v1/auth/logout-all", request().path)
        replies.add(Response(503, "{}"))
        assertEquals(503, failure { client.logoutEverywhere(session) }.statusCode)
        assertEquals("POST", request().method)
    }

    @Test fun `HA-15 credits summary uses authenticated read-only endpoint`() = runBlocking {
        replies.add(Response(200, """{
          "balanceMicro":12500000,"balanceCredits":12,"openHoldsMicro":500000,"debtMicro":0,
          "minBalanceToStartMicro":1000000,"aiBlocked":false,"hostedAiAvailable":true,
          "currentTermsVersion":"2026-12-16","termsAccepted":true,"activeModels":["fast-model"],
          "rateCardVersion":1,
          "lots":[{"id":"lot-1","source":"voucher","initialMicro":20000000,
            "remainingMicro":12000000,"remainingCredits":12,"grantedAt":"2026-12-16T00:00:00Z",
            "expiresAt":"2027-01-15T18:29:59Z"}],
          "today":{"usedMicro":3500000,"dailyCapMicro":10000000,
            "remainingCapMicro":6500000,"resetsAt":"2026-12-16T18:30:00Z"},
          "approximateCosts":{"available":true,"note":null,"typedMealMicro":120000,
            "mealPhotoMicro":450000,"barcodeWebSearchMicro":null},
          "recentRequests":[]
        }""".trimIndent()))

        val result = client.fetchCreditsSummary(session)

        assertEquals(12L, result.balanceCredits)
        assertEquals(12_000_000L, result.lots.single().remainingMicro)
        val sent = request()
        assertEquals("GET", sent.method)
        assertEquals("/api/credits", sent.path)
        assertEquals("Bearer $session", sent.authorization)
        assertEquals("", sent.body)
    }

    @Test fun `HA-41 voucher redemption sends entered code and accepted Terms only to authenticated route`() = runBlocking {
        replies.add(Response(200, """{
          "creditsAdded":100,"creditsAddedMicro":100000000,
          "expiresAt":"2027-02-14T18:29:59Z","debtRepaidMicro":0,
          "balanceMicro":100000000,"balanceCredits":100,
          "acceptedTermsVersion":"2026-12-16"
        }"""))

        val receipt = client.redeemVoucher(session, " ahrl 1234 5678 9abc ", "2026-12-16")

        assertEquals(100, receipt.creditsAdded)
        assertEquals("2026-12-16", receipt.acceptedTermsVersion)
        val sent = request()
        assertEquals("POST", sent.method)
        assertEquals("/api/credits/vouchers/redeem", sent.path)
        assertEquals("Bearer $session", sent.authorization)
        val body = Json.parseToJsonElement(sent.body).jsonObject
        assertEquals(" ahrl 1234 5678 9abc ", body.getValue("code").jsonPrimitive.content)
        assertEquals("2026-12-16", body.getValue("acceptedTermsVersion").jsonPrimitive.content)
    }

    @Test fun `HA-48 a waiting voucher is redeemed by its id with no code in the body`() = runBlocking {
        replies.add(Response(200, """{
          "creditsAdded":100,"creditsAddedMicro":100000000,"expiresAt":"2027-02-17T18:29:59Z",
          "debtRepaidMicro":0,"balanceMicro":100000000,"balanceCredits":100,
          "acceptedTermsVersion":"2026-12-16"
        }"""))

        client.redeemVoucher(session, "", null, requestId = "tap-1", voucherId = "0193f0aa-0000-7000-8000-000000000001")

        val body = Json.parseToJsonElement(request().body).jsonObject
        assertEquals("0193f0aa-0000-7000-8000-000000000001", body.getValue("voucherId").jsonPrimitive.content)
        assertEquals(false, body.containsKey("code"))
        assertEquals(false, body.containsKey("acceptedTermsVersion"))
    }

    private class FakeGate(override val enabled: Boolean, private val headers: Map<String, String>) :
        com.piyushdoorwar.ahaarly.core.integrity.IntegrityGate {
        val begun = mutableListOf<Pair<com.piyushdoorwar.ahaarly.core.integrity.IntegrityAction, String?>>()
        override fun begin(action: com.piyushdoorwar.ahaarly.core.integrity.IntegrityAction, requestId: String?) =
            object : com.piyushdoorwar.ahaarly.core.integrity.IntegrityAttempt {
                init { begun += action to requestId }
                override suspend fun headers() = this@FakeGate.headers
            }
    }

    private val redeemed = """{
          "creditsAdded":100,"creditsAddedMicro":100000000,"expiresAt":"2027-02-17T18:29:59Z",
          "debtRepaidMicro":0,"balanceMicro":100000000,"balanceCredits":100,
          "acceptedTermsVersion":"2026-12-16"
        }"""

    @Test fun `PI-12 PI-14 with integrity On a redemption binds its Idempotency-Key and sends the integrity headers`() = runBlocking {
        val gate = FakeGate(true, mapOf("Ahaarly-Integrity-Error" to "TIMEOUT", "Ahaarly-Integrity-Ms" to "2000"))
        replies.add(Response(200, redeemed))
        client.redeemVoucher(session, "AHRL-1234-5678-9ABC", "2026-12-16", integrity = gate)
        val first = request()
        val key = first.headers.getValue("Idempotency-Key")
        java.util.UUID.fromString(key)
        assertEquals(listOf(com.piyushdoorwar.ahaarly.core.integrity.IntegrityAction.VOUCHER_REDEEM to key), gate.begun)
        assertEquals("TIMEOUT", first.headers["Ahaarly-Integrity-Error"])
        assertEquals("2000", first.headers["Ahaarly-Integrity-Ms"])
        assertNull(first.headers["Ahaarly-Integrity-Token"])

        // A retry of the same redemption reuses its key; each new redemption gets a new one.
        val retryKey = "3f2b8c1e-5d4a-4e7b-9c0d-1a2b3c4d5e6f"
        repeat(2) {
            replies.add(Response(200, redeemed))
            client.redeemVoucher(session, "AHRL-1234-5678-9ABC", "2026-12-16", requestId = retryKey, integrity = gate)
            assertEquals(retryKey, request().headers["Idempotency-Key"])
        }
        replies.add(Response(200, redeemed))
        client.redeemVoucher(session, "AHRL-1234-5678-9ABC", "2026-12-16", integrity = gate)
        assertNotEquals(key, request().headers["Idempotency-Key"])
    }

    @Test fun `PI-01 with integrity Off a redemption sends no integrity header and no new key`() = runBlocking {
        replies.add(Response(200, redeemed))
        client.redeemVoucher(session, "AHRL-1234-5678-9ABC", "2026-12-16")
        val sent = request()
        assertTrue(sent.headers.keys.none { it.startsWith("Ahaarly-Integrity-") })
        assertNull(sent.headers["Idempotency-Key"])
    }

    @Test fun `HA-70b Terms conflict exposes only the authoritative current Terms version`() = runBlocking {
        replies.add(Response(409,
            """{"error":"terms_required","currentTermsVersion":"2026-12-17"}"""))

        val error = failure { client.redeemVoucher(session, "AHRL-1234-5678-9ABC", "2026-12-16") }

        assertEquals(409, error.statusCode)
        assertEquals("terms_required", error.errorCode)
        assertEquals("2026-12-17", error.currentTermsVersion)
        assertEquals("/api/credits/vouchers/redeem", request().path)
    }

    @Test fun `RL-26 SC-09 daily quota is terminal but transient failures retry the identical draft`() = runBlocking {
        val draft = """{"name":"Invented food"}"""
        for ((status, code) in listOf(400 to "invalid_product_fields", 401 to "session_expired",
            429 to "daily_draft_limit", 429 to "rate_limited", 503 to "unavailable")) {
            replies.add(Response(status, """{"error":"$code"}""", "60"))
            val e = failure { client.submitCatalogDraft(draft, session) }
            assertEquals(code, e.errorCode)
            assertEquals(status == 503 || code == "rate_limited", shouldRetryCatalogDraft(e.statusCode, e.errorCode))
            assertEquals(draft, request().body)
        }
        replies.add(Response(202, """{"id":"invented-draft"}"""))
        client.submitCatalogDraft(draft, session)
        assertEquals(draft, request().body)
    }

    private val workerDraft = CatalogDraftSubmission("01234567890128", "Invented snack", "Example", "180 g", "g",
        mapOf("kcal" to 350.0, "protein_g" to 18.0, "carbs_g" to 56.0, "fat_g" to 6.0),
        "label_photo", "matched", "claude_image", "1.2.3", capture = "chat")
    private val workerBody get() = Json.encodeToString(workerDraft)
    private fun missingProduct() = Response(404, """{"error":"product_not_found"}""")
    private fun assertLookup() {
        val sent = request()
        assertEquals("GET", sent.method)
        assertEquals("/api/v1/catalog/products/${workerDraft.barcode}", sent.path)
        assertEquals("Bearer $session", sent.authorization)
    }
    private fun assertDraft() {
        val sent = request()
        assertEquals("POST", sent.method)
        assertEquals("/api/v1/catalog/drafts", sent.path)
        assertEquals(workerBody, sent.body)
        assertEquals("Bearer $session", sent.authorization)
    }
    private fun assertNoRequest() = assertNull(requests.poll())

    @Test fun `RL-26 SC-08 PK-18 blocked or revoked sharing cannot send a worker draft`() = runBlocking {
        for ((enabled, owner) in listOf(false to "owner", true to "different-owner")) {
            val result = runCatalogDraftAttempt(workerDraft, workerBody,
                { catalogShareDecision(enabled, "owner", owner) == CatalogShareDecision.READY },
                { error("Blocked work must not read a session") }, client)
            assertEquals(CatalogDraftAttempt.NOT_SHARED, result)
            assertNoRequest()
        }
        // Consent/marker may change while the lookup is in flight.
        replies.add(missingProduct())
        var checks = 0
        val result = runCatalogDraftAttempt(workerDraft, workerBody, { ++checks == 1 }, { session }, client)
        assertEquals(CatalogDraftAttempt.NOT_SHARED, result)
        assertLookup()
        assertNoRequest()
        assertEquals(2, checks)
    }

    @Test fun `RL-26 SC-07 worker retries unchanged payload after outage and 503 then stops after success`() = runBlocking {
        suspend fun attempt() = runCatalogDraftAttempt(workerDraft, workerBody, { true }, { session }, client)
        assertEquals(CatalogDraftAttempt.RETRY,
            runCatalogDraftAttempt(workerDraft, workerBody, { true }, { null }, client))
        assertNoRequest()
        disconnectNext.set(true)
        assertEquals(CatalogDraftAttempt.RETRY, attempt())
        assertNoRequest()
        replies.add(missingProduct())
        replies.add(Response(503, """{"error":"unavailable"}"""))
        assertEquals(CatalogDraftAttempt.RETRY, attempt())
        assertLookup()
        assertDraft()
        replies.add(missingProduct())
        replies.add(Response(202, """{"id":"invented-draft"}"""))
        assertEquals(CatalogDraftAttempt.SHARED, attempt())
        assertLookup()
        assertDraft()
        assertNoRequest()
    }

    @Test fun `RL-26 SC-09 worker stops on terminal responses and handles existing products`() = runBlocking {
        for ((status, code) in listOf(400 to "invalid_product_fields", 401 to "session_expired",
            429 to "daily_draft_limit", 409 to "catalog_product_exists", 429 to "rate_limited")) {
            replies.add(missingProduct())
            replies.add(Response(status, """{"error":"$code"}"""))
            val expected = when (code) {
                "catalog_product_exists" -> CatalogDraftAttempt.ALREADY_LISTED
                "rate_limited" -> CatalogDraftAttempt.RETRY
                "invalid_product_fields" -> CatalogDraftAttempt.INVALID
                "daily_draft_limit" -> CatalogDraftAttempt.QUOTA
                else -> CatalogDraftAttempt.NOT_SHARED
            }
            assertEquals(expected, runCatalogDraftAttempt(workerDraft, workerBody, { true }, { session }, client))
            assertLookup()
            assertDraft()
            assertNoRequest()
        }
        // Existing catalog product suppresses POST entirely.
        val contract = Json.parseToJsonElement(
            checkNotNull(javaClass.getResourceAsStream("/contracts/operations.json")).bufferedReader().use { it.readText() }
        ).jsonObject
        replies.add(Response(200, contract.getValue("lookupResponse").toString()))
        assertEquals(CatalogDraftAttempt.ALREADY_LISTED,
            runCatalogDraftAttempt(workerDraft, workerBody, { true }, { session }, client))
        assertLookup()
        assertNoRequest()
        // Non-product 404 and revoked session at the lookup stage must not proceed to POST.
        for ((status, code) in listOf(404 to "unknown_route", 401 to "session_expired")) {
            replies.add(Response(status, """{"error":"$code"}"""))
            val expected = if (status == 404) CatalogDraftAttempt.FAILED else CatalogDraftAttempt.NOT_SHARED
            assertEquals(expected,
                runCatalogDraftAttempt(workerDraft, workerBody, { true }, { session }, client))
            assertLookup()
            assertNoRequest()
        }
    }

    @Test fun `RL-26 RP-03 report containing a session or API key is rejected before transport`() = runBlocking {
        val payload = ReplyReportPayload("invented-report", "Invented reply", "other", null, null, null, "1.2.3")
        for (unsafe in listOf(payload.copy(reply = "Leaked $session"), payload.copy(comment = session),
            payload.copy(model = session), payload.copy(comment = "sk-" + "ant-invented"))) {
            try {
                client.submitReplyReport(session, unsafe)
                fail("Expected credential rejection")
            } catch (_: IllegalArgumentException) { }
            assertNoRequest()
        }
        assertTrue(payload.copy(comment = "invented-key-value").containsCredential("invented-key-value"))
        assertFalse(payload.containsCredential(""))
    }

    @Test fun `RL-26 RP-03 reply report sends an allowlisted payload not the session credential`() = runBlocking {
        replies.add(Response(202, """{"id":"invented-report"}"""))
        client.submitReplyReport(session, ReplyReportPayload("invented-report", "Invented reply", "other", null, null, null, "1.2.3"))
        val sent = request()
        assertEquals("/api/v1/reports", sent.path)
        assertEquals("Bearer $session", sent.authorization)
        assertFalse(sent.body.contains(session))
        assertEquals(setOf("id", "reply", "reason", "comment", "model", "promptVersion", "appVersion"),
            Json.parseToJsonElement(sent.body).jsonObject.keys)
    }


    @Test fun `RL-27 shared auth and profile contract examples match Android HTTP requests and responses`() = runBlocking {
        val contract = Json.parseToJsonElement(
            checkNotNull(javaClass.getResourceAsStream("/contracts/auth.json")).bufferedReader().use { it.readText() }
        ).jsonObject
        fun example(name: String) = contract.getValue(name)
        val responseJson = Json { encodeDefaults = true; explicitNulls = false }

        replies.add(Response(200, example("signInResponse").toString()))
        val result = client.exchangeGoogleIdToken("invented-google-value")
        assertEquals(example("signInRequest"), Json.parseToJsonElement(request().body))
        assertEquals(example("signInResponse"), Json.parseToJsonElement(responseJson.encodeToString(result)))

        val update = UpdateProfilePayload("Contract Updated",
            RemoteProfilePayload(1995, "other", "maintain", 2000, 110, 2500, 9000, "Invented preferences"),
            listOf("nutrition_prompt_v1"))
        replies.add(Response(200, example("profileResponse").toString()))
        val updated = client.updateProfile(result.sessionToken, update)
        assertEquals(example("profileRequest"), Json.parseToJsonElement(request().body))
        assertEquals(example("profileResponse"), Json.parseToJsonElement(responseJson.encodeToString(updated)))

        replies.add(Response(200, example("profileResponse").toString()))
        val me = client.fetchMe(result.sessionToken)
        assertEquals("/api/v1/me", request().path)
        assertEquals(example("profileResponse"), Json.parseToJsonElement(responseJson.encodeToString(me)))
    }


    @Test fun `RL-27 shared catalog report deletion and logout contracts`() = runBlocking {
        val contract = Json.parseToJsonElement(
            checkNotNull(javaClass.getResourceAsStream("/contracts/operations.json")).bufferedReader().use { it.readText() }
        ).jsonObject
        fun example(name: String) = contract.getValue(name)
        fun status(name: String) = example(name).jsonPrimitive.int
        fun body(name: String) = example(name).toString()
        fun sent(method: String, path: String, expectedBody: String? = null) {
            val actual = request()
            assertEquals(method, actual.method)
            assertEquals(path, actual.path)
            assertEquals("Bearer $session", actual.authorization)
            if (expectedBody == null) assertEquals("", actual.body)
            else assertEquals(Json.parseToJsonElement(expectedBody), Json.parseToJsonElement(actual.body))
        }

        val draft = CatalogDraftSubmission("01234567890128", "Invented snack", "Example", "180 g", "g",
            mapOf("kcal" to 350.0, "protein_g" to 18.0, "carbs_g" to 56.0, "fat_g" to 6.0, "sodium" to 120.0),
            "label_photo", "matched", "claude_image", "1.2.3", capture = "chat")
        val draftJson = Json.encodeToString(draft)
        replies.add(Response(202, body("draftResponse")))
        client.submitCatalogDraft(draftJson, session)
        sent("POST", "/api/v1/catalog/drafts", body("draftRequest"))

        for ((code, name) in listOf(409 to "draftConflict", 429 to "draftQuota")) {
            replies.add(Response(code, body(name)))
            val error = failure { client.submitCatalogDraft(draftJson, session) }
            assertEquals(code, error.statusCode)
            assertEquals(example(name).jsonObject.getValue("error").jsonPrimitive.content, error.errorCode)
            assertFalse(shouldRetryCatalogDraft(code, error.errorCode))
            sent("POST", "/api/v1/catalog/drafts", body("draftRequest"))
        }

        val lookupPath = "/api/v1/catalog/products/${draft.barcode}"
        replies.add(Response(200, body("lookupResponse")))
        val lookup = client.lookupBarcode(draft.barcode, session)
        assertEquals(BarcodeProduct(draft.barcode,
            BarcodeProduct.Facts(draft.name, draft.brand, draft.quantity, draft.basis, draft.nutrients),
            1, "label_photo"), lookup)
        sent("GET", lookupPath)
        replies.add(Response(404, body("missingProduct")))
        assertEquals("product_not_found", failure { client.lookupBarcode(draft.barcode, session) }.errorCode)
        sent("GET", lookupPath)

        replies.add(Response(200, body("capabilitiesResponse")))
        assertFalse(client.canSeedCatalog(session))
        sent("GET", "/api/v1/catalog/capabilities")
        replies.add(Response(status("localMatchStatus")))
        client.recordLocalCatalogMatch(session)
        sent("POST", "/api/v1/catalog/local-match")

        val report = ReplyReportPayload("00000000-0000-0000-0000-000000000002", "Invented reply",
            "other", null, null, null, "1.2.3")
        replies.add(Response(status("reportStatus")))
        client.submitReplyReport(session, report)
        sent("POST", "/api/v1/reports", body("reportRequest"))
        replies.add(Response(400, body("invalidReport")))
        assertEquals("invalid_report", failure { client.submitReplyReport(session, report) }.errorCode)
        sent("POST", "/api/v1/reports", body("reportRequest"))

        replies.add(Response(200, body("deletionResponse")))
        val receipt = client.requestDeletion(session)
        assertEquals(example("deletionResponse"), Json.parseToJsonElement(Json.encodeToString(receipt)))
        sent("POST", "/api/v1/me/deletion-request")

        replies.add(Response(204))
        client.logout(session)
        sent("POST", "/api/v1/auth/logout")
        assertEquals(204, status("logoutStatus"))
        replies.add(Response(401, body("unauthorized")))
        assertEquals("unauthorized", failure { client.fetchMe(session) }.errorCode)
        sent("GET", "/api/v1/me")

        for ((code, name) in listOf(403 to "pendingDeletion", 409 to "completedDeletion")) {
            replies.add(Response(code, body(name)))
            val error = failure { client.exchangeGoogleIdToken("invented-google-value") }
            val notice = checkNotNull(error.deletion)
            assertEquals(example(name), Json.parseToJsonElement(Json { explicitNulls = false }.encodeToString(notice)))
            assertEquals(code, error.statusCode)
            assertNull(request().authorization)
        }
        replies.add(Response(403, body("waitlisted")))
        val wait = checkNotNull(failure { client.exchangeGoogleIdToken("invented-google-value") }.waitlist)
        assertEquals(example("waitlisted").jsonObject.getValue("accountId").jsonPrimitive.content, wait.accountId)
        assertEquals(example("waitlisted").jsonObject.getValue("position").jsonPrimitive.int, wait.position)
        assertNull(request().authorization)
    }


    @Test fun `RL-26 GA-03 GA-06 HTTP rejection clears only matching current session`() = runBlocking {
        var activeToken: String? = session
        var signOuts = 0
        var message: String? = null
        suspend fun handle(status: Int, rejected: String): Boolean =
            com.piyushdoorwar.ahaarly.ui.auth.rejectCurrentSession(status, rejected,
                currentToken = { activeToken },
                signOut = { reason -> activeToken = null; signOuts++; message = reason })
        for (status in listOf(429, 503)) {
            replies.add(Response(status, """{"error":"unavailable"}"""))
            val error = failure { client.fetchMe(session) }
            assertFalse(handle(error.statusCode, session))
            assertEquals(session, activeToken)
            request()
        }
        disconnectNext.set(true)
        try { client.fetchMe(session); fail("Expected outage") }
        catch (_: IOException) { }
        assertEquals(session, activeToken)
        assertEquals(0, signOuts)
        assertNoRequest()
        replies.add(Response(401, """{"error":"session_expired"}"""))
        val expired = failure { client.fetchMe(session) }
        request()
        activeToken = "invented-new-session"
        assertFalse(handle(expired.statusCode, session))
        assertEquals("invented-new-session", activeToken)
        activeToken = session
        assertTrue(handle(expired.statusCode, session))
        assertNull(activeToken)
        assertTrue(message.orEmpty().contains("expired"))
        assertFalse(handle(expired.statusCode, session))
        assertEquals(1, signOuts)
        activeToken = session
        replies.add(Response(403, """{"error":"account_disabled"}"""))
        val revoked = failure { client.fetchMe(session) }
        request()
        assertTrue(handle(revoked.statusCode, session))
        assertNull(activeToken)
        assertTrue(message.orEmpty().contains("disabled"))
        assertEquals(2, signOuts)
    }

    @Test fun `RL-26 GA-05 production guard refuses unapproved origins before transport`() = runBlocking {
        for (origin in listOf("http://ahaarly.com", "https://example.invalid", "https://ahaarly.com:444")) {
            val blocked = BackendAuthClient("1.2.3", BackendVersionGate("1.2.3"), origin)
            try { blocked.fetchMe(session); fail("Expected blocked host") }
            catch (e: IOException) { assertEquals("Blocked API host", e.message) }
        }
    }
}
