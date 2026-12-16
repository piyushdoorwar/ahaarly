package com.piyushdoorwar.ahaarly.core.telemetry

import java.net.SocketTimeoutException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryCoreTest {
    @Test fun `RL-27 telemetry request matches the shared Worker fixture`() {
        val example = Json.parseToJsonElement(checkNotNull(javaClass.getResourceAsStream("/contracts/telemetry.json"))
            .bufferedReader().use { it.readText() }).jsonObject.getValue("request")
        val batch = TelemetryBatch("7c9e6679-7425-40de-944b-e07fc1f90ae7", "0.3.3", 35, listOf(
            TelemetryEvent("feature", "chat_message_sent", "day_chat", "with_photo"),
            TelemetryEvent("health_connect", "hc_read", "dashboard", "steps"),
            TelemetryEvent("feature", "proposal_confirmed", "day_chat", "food", secondary = 3.0),
        ))
        assertEquals(example, Json.parseToJsonElement(TelemetryScrubber.encodeBatch(batch)))
    }


    @Test
    fun `OB-05 validates anonymous UUIDv4 install IDs and suppresses dev build uploads`() {
        assertTrue(TelemetryScrubber.isValidInstallId("7c9e6679-7425-40de-944b-e07fc1f90ae7"))
        assertFalse(TelemetryScrubber.isValidInstallId("not-a-uuid"))
        assertFalse(TelemetryScrubber.isValidInstallId("user@example.com"))
        assertFalse(TelemetryScrubber.isValidInstallId(null))

        assertFalse(TelemetryConfig.isUploadEligibleVersion("0.0.0-dev"))
        assertFalse(TelemetryConfig.isUploadEligibleVersion("dev"))
        assertTrue(TelemetryConfig.isUploadEligibleVersion("0.3.3"))
        assertTrue(TelemetryConfig.isAllowedEndpoint("https://ahaarly.piyushdoorwar.com/telemetry/v1/android"))
        assertFalse(TelemetryConfig.isAllowedEndpoint("http://ahaarly.piyushdoorwar.com/telemetry/v1/android"))
    }

    @Test
    fun `OB-06 drops oldest non-crash events first when bounded queue overflows`() {
        val crash = TelemetryScrubber.buildCrashEvent(IllegalStateException("ate paneer"), screen = "day_chat")
        val features = (1..105).map { idx ->
            TelemetryEvent(
                category = "feature",
                name = "chat_message_sent",
                screen = "day_chat",
                detail = if (idx % 2 == 0) "with_photo" else "text_only",
            )
        }
        val trimmed = TelemetryScrubber.trimQueue(listOf(crash) + features, maxEvents = 100)
        assertEquals(100, trimmed.size)
        assertEquals("crash", trimmed.first().category)
        assertEquals("uncaught_exception", trimmed.first().name)
    }

    @Test
    fun `OB-07 enforces event allow-list and strips Throwable messages, keys, barcodes, emails, and URIs`() {
        assertNull(
            TelemetryScrubber.sanitizeEvent(
                TelemetryEvent(category = "feature", name = "raw_meal_text", detail = "idli sambar"),
            ),
        )
        assertNull(
            TelemetryScrubber.sanitizeEvent(
                TelemetryEvent(category = "feature", name = "chat_message_sent", detail = "idli sambar"),
            ),
        )

        val validHc = TelemetryScrubber.sanitizeEvent(
            TelemetryEvent(category = "health_connect", name = "hc_read", screen = "dashboard", detail = "steps"),
        )
        assertNotNull(validHc)
        assertEquals("steps", validHc!!.detail)

        val fakeKey = listOf("sk", "ant", "fixture0123456789abcdef").joinToString("-")
        val sensitiveCrash = IllegalArgumentException(
            "Meal 'masala dosa' failed for person@example.org barcode 8901030865275 " +
                "key $fakeKey Bearer sess_token_999 content://media/external/images/7",
        )
        val crashEvent = TelemetryScrubber.buildCrashEvent(sensitiveCrash, screen = "barcode")
        val encoded = TelemetryScrubber.encodeBatch(
            TelemetryBatch(
                installId = "7c9e6679-7425-40de-944b-e07fc1f90ae7",
                appVersion = "0.3.3",
                sdkInt = 35,
                events = listOf(crashEvent),
            ),
        )

        assertTrue(encoded.contains("java.lang.IllegalArgumentException"))
        assertFalse(encoded.contains("masala dosa"))
        assertFalse(encoded.contains("person@example.org"))
        assertFalse(encoded.contains("8901030865275"))
        assertFalse(encoded.contains("sk-ant-"))
        assertFalse(encoded.contains("sess_token_999"))
        assertFalse(encoded.contains("content://"))

        assertEquals("timeout", TelemetryScrubber.classifyErrorCode(SocketTimeoutException("slow")))
        assertEquals("permission_denied", TelemetryScrubber.classifyErrorCode(SecurityException("denied")))
        assertEquals("http_429", TelemetryScrubber.classifyErrorCode(RuntimeException(), httpStatus = 429))
    }

    @Test
    fun `OB-06a Claude API errors map to fixed reason codes`() {
        assertEquals("grammar_too_large", ClaudeErrorReason.of(400, "invalid_request_error",
            "The compiled grammar is too large, which would cause performance issues. Simplify your tool schemas."))
        assertEquals("prompt_too_long", ClaudeErrorReason.of(400, "invalid_request_error", "prompt is too long: 1 tokens > 0 maximum"))
        assertEquals("invalid_tool_schema", ClaudeErrorReason.of(400, "invalid_request_error", "tools.0.input_schema: invalid schema"))
        assertEquals("invalid_request", ClaudeErrorReason.of(400, "invalid_request_error", "messages.0: an invented problem"))
        assertEquals("model_not_found", ClaudeErrorReason.of(404, "not_found_error", "model: invented-model"))
        assertEquals("auth", ClaudeErrorReason.of(401, "authentication_error", null))
        assertEquals("insufficient_credits", ClaudeErrorReason.of(402, "insufficient_credits", "Not enough credits."))
        assertEquals("daily_limit", ClaudeErrorReason.of(429, "daily_limit", "Daily AI limit reached."))
        assertEquals("ai_paused", ClaudeErrorReason.of(503, "ai_paused", "AI is paused right now."))
        assertEquals("ai_blocked", ClaudeErrorReason.of(403, "ai_blocked", "AI is not available for this account."))
        assertEquals("rate_limited", ClaudeErrorReason.of(429, null, null))
        assertEquals("overloaded", ClaudeErrorReason.of(529, "overloaded_error", null))
        assertEquals("server_error", ClaudeErrorReason.of(500, "api_error", null))
        assertEquals("other", ClaudeErrorReason.of(null, null, null))
        assertTrue(ClaudeErrorReason.of(400, "invalid_request_error", "anything") in ClaudeErrorReason.all)
    }

    @Test
    fun `OB-06a error events keep listed reasons and tiers and never the API message`() {
        val kept = TelemetryScrubber.sanitizeEvent(TelemetryEvent(category = "error", name = "claude_error",
            screen = "day_chat", errorCode = "http_400", reason = "grammar_too_large", tier = "fast", detail = "free text"))
        assertEquals("grammar_too_large", kept?.reason)
        assertEquals("fast", kept?.tier)
        assertEquals("", kept?.detail)
        val dropped = TelemetryScrubber.sanitizeEvent(TelemetryEvent(category = "error", name = "claude_error",
            reason = "The compiled grammar is too large", tier = "claude-haiku-5-5"))
        assertEquals("", dropped?.reason)
        assertEquals("", dropped?.tier)
        val feature = TelemetryScrubber.sanitizeEvent(TelemetryEvent(category = "feature", name = "dashboard_opened",
            reason = "auth", tier = "fast"))
        assertEquals("", feature?.reason)
        assertEquals("", feature?.tier)
    }

    @Test
    fun `OB-L15 device fields are scrubbed bounded and restricted to app open`() {
        val raw = TelemetryEvent(
            category = "lifecycle", name = "app_open",
            manufacturer = "  Example Maker  ", model = "M".repeat(45),
            language = "en", formFactor = "phone",
        )
        val clean = requireNotNull(TelemetryScrubber.sanitizeEvent(raw))
        assertEquals("Example Maker", clean.manufacturer)
        assertEquals("M".repeat(40), clean.model)
        assertEquals("en", clean.language)
        assertEquals("phone", clean.formFactor)
        assertEquals(clean, TelemetryScrubber.decodeEvent(TelemetryScrubber.encodeEvent(clean)))
        val suspicious = raw.copy(manufacturer = "X".repeat(42) + " person@example.org",
            model = "8901234567890", language = "en-US", formFactor = "desktop")
        val dropped = requireNotNull(TelemetryScrubber.sanitizeEvent(suspicious))
        assertEquals(listOf("", "", "", ""), listOf(dropped.manufacturer, dropped.model, dropped.language, dropped.formFactor))
        assertEquals("", TelemetryScrubber.sanitizeDeviceLabel("X\nY"))
        assertEquals("", TelemetryScrubber.sanitizeDeviceLabel("X\u0000Y"))
        for ((category, name) in listOf("feature" to "dashboard_opened", "error" to "claude_error",
            "crash" to "uncaught_exception", "health_connect" to "hc_read")) {
            val event = requireNotNull(TelemetryScrubber.sanitizeEvent(raw.copy(category = category, name = name)))
            assertEquals(listOf("", "", "", ""), listOf(event.manufacturer, event.model, event.language, event.formFactor))
        }
        val legacy = requireNotNull(TelemetryScrubber.decodeEvent("""{"category":"lifecycle","name":"app_open"}"""))
        assertEquals("", legacy.manufacturer)
        assertEquals("", legacy.model)
        assertEquals("", legacy.language)
        assertEquals("", legacy.formFactor)
        assertEquals("", TelemetryScrubber.deviceFormFactor(0))
        assertEquals("phone", TelemetryScrubber.deviceFormFactor(599))
        assertEquals("tablet", TelemetryScrubber.deviceFormFactor(600))
        assertEquals("", TelemetryScrubber.sanitizeDeviceLanguage("en\n"))
    }

    @Test
    fun `OB-06b a queued error pulls the next upload to one minute after the last attempt`() {
        val scheduled = 900_000L
        assertEquals(scheduled, TelemetryConfig.nextUploadAt(lastAttemptMs = 0L, scheduledMs = scheduled, errorPending = false))
        assertEquals(60_000L, TelemetryConfig.nextUploadAt(lastAttemptMs = 0L, scheduledMs = scheduled, errorPending = true))
        assertEquals(scheduled, TelemetryConfig.nextUploadAt(lastAttemptMs = 880_000L, scheduledMs = scheduled, errorPending = true))
        assertEquals(scheduled, TelemetryConfig.nextUploadAt(lastAttemptMs = null, scheduledMs = scheduled, errorPending = true))
    }
    @Test fun `OB-L3 accepts fixed names and strips all unrelated fields`() {
        val names = setOf("signed_in", "hosted_ai_intro_seen", "first_message", "first_log_confirmed",
            "hc_permission_granted", "first_drink", "first_my_food")
        assertEquals(names, TelemetryScrubber.eventsByCategory["onboarding"])
        names.forEach { name ->
            val raw = TelemetryEvent("onboarding", name, screen = "auth", detail = "private@example.com",
                secondary = 42.0, manufacturer = "private")
            val expected = TelemetryEvent("onboarding", name)
            assertEquals(expected, TelemetryScrubber.sanitizeEvent(raw))
            assertEquals(expected, TelemetryScrubber.decodeEvent(TelemetryScrubber.encodeEvent(expected)))
        }
        assertNull(TelemetryScrubber.sanitizeEvent(TelemetryEvent("onboarding", "private@example.com")))
        assertNull(TelemetryScrubber.sanitizeEvent(TelemetryEvent("onboarding", "signed_in", count = 2)))
    }
    @Test fun `OB-L4 exact markers do not conflate broad age windows`() {
        val first = java.time.LocalDate.of(2026, 12, 15).toEpochDay()
        val expected = mapOf(0L to ("0" to ""), 1L to ("1" to "1"), 2L to ("2-6" to ""),
            6L to ("2-6" to ""), 7L to ("7-13" to "7"), 8L to ("7-13" to ""),
            13L to ("7-13" to ""), 14L to ("14-29" to ""), 29L to ("14-29" to ""),
            30L to ("30+" to "30"), 31L to ("30+" to ""))
        expected.forEach { (age, pair) ->
            val value = checkNotNull(RetentionAge.from(first, first + age))
            assertEquals(pair.first, value.bucket)
            assertEquals(pair.second, value.exactDay)
            assertEquals("2026-12-14", value.week)
            assertTrue(RetentionAge.valid(value.bucket, value.week, value.exactDay))
        }
        assertNull(RetentionAge.from(first, first - 1))
        assertFalse(RetentionAge.valid("7-13", "2026-12-15", "7"))
        assertFalse(RetentionAge.valid("7-13", "2026-12-14", "30"))
        val event = TelemetryEvent("lifecycle", "app_open", installAgeBucket = "7-13",
            installCohortWeek = "2026-12-14", returnDay = "7")
        assertEquals(event, TelemetryScrubber.decodeEvent(TelemetryScrubber.encodeEvent(event)))
        assertNull(TelemetryScrubber.sanitizeEvent(event.copy(returnDay = "30")))
        val unrelated = event.copy(category = "feature", name = "dashboard_opened")
        assertEquals(TelemetryEvent("feature", "dashboard_opened"), TelemetryScrubber.sanitizeEvent(unrelated))
        val legacy = TelemetryEvent("lifecycle", "app_open")
        assertEquals(legacy, TelemetryScrubber.sanitizeEvent(legacy))
    }
}
