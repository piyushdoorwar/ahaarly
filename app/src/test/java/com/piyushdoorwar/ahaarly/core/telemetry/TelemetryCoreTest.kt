package com.piyushdoorwar.ahaarly.core.telemetry

import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryCoreTest {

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
}
