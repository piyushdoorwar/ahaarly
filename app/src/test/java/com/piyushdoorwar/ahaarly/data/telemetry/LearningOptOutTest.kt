package com.piyushdoorwar.ahaarly.data.telemetry

import android.app.Application
import com.piyushdoorwar.ahaarly.core.telemetry.LearningSummary
import com.piyushdoorwar.ahaarly.core.telemetry.TelemetryEvent
import com.piyushdoorwar.ahaarly.core.telemetry.TelemetryScrubber
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class LearningOptOutTest {
    @Test fun `RSI-02 collection off deletes learning queue and blocks further collection`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val settings = SettingsStore(context)
        val telemetry = AppTelemetry(context, settings)
        val queue = File(context.cacheDir, "telemetry/queue.json")
        val event = TelemetryEvent("learning", "turn_execution", learning = LearningSummary(skill = "reply"))
        try {
            telemetry.setDiagnosticsEnabled(true)
            telemetry.enqueueLearning(event)
            assertEquals("learning", TelemetryScrubber.decodeQueue(queue.readText()).single().category)
            val receipt = File(context.noBackupFilesDir, "telemetry-learning-receipts")
            telemetry.recordExecution(event, "local-turn", null, telemetry.learningGeneration())
            assertTrue(receipt.exists())
            assertFalse(receipt.readText().contains("local-turn"))
            telemetry.setDiagnosticsEnabled(false)
            assertFalse(receipt.exists())
            assertFalse(queue.exists())
            telemetry.enqueueLearning(event)
            assertFalse(queue.exists())
            telemetry.setDiagnosticsEnabled(true)
            telemetry.enqueueLearning(event)
            assertEquals(1, TelemetryScrubber.decodeQueue(queue.readText()).size)
        } finally { telemetry.setDiagnosticsEnabled(false) }
    }
    @Test fun `OB-L3 milestone claims persist across store instances and reset only with consent epoch`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val settings = SettingsStore(context)
        try {
            settings.setDiagnosticsEnabled(true)
            val id = settings.getOrCreateTelemetryInstallId()
            assertNotNull(id)
            val claims = kotlinx.coroutines.coroutineScope {
                List(12) { async { SettingsStore(context).claimOnboarding("signed_in") } }.map { it.await() }
            }
            assertEquals(1, claims.count { it })
            assertFalse(SettingsStore(context).claimOnboarding("signed_in"))
            assertTrue(settings.claimOnboarding("hosted_ai_intro_seen"))
            assertFalse(settings.claimOnboarding("private@example.com"))
            assertEquals(id, settings.getOrCreateTelemetryInstallId())
            settings.setDiagnosticsEnabled(false)
            assertFalse(settings.claimOnboarding("first_message"))
            assertNull(settings.getOrCreateTelemetryInstallId())
            settings.setDiagnosticsEnabled(true)
            assertNotEquals(id, settings.getOrCreateTelemetryInstallId())
            assertTrue(settings.claimOnboarding("signed_in"))
            assertFalse(settings.claimOnboarding("signed_in"))
        } finally { settings.setDiagnosticsEnabled(false) }
    }
    @Test fun `OB-L4 daily claims survive restart reject rollback and reset with consent`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val settings = SettingsStore(context)
        val day = java.time.LocalDate.of(2026, 12, 15).toEpochDay()
        try {
            settings.setDiagnosticsEnabled(true)
            val claims = kotlinx.coroutines.coroutineScope {
                List(12) { async { SettingsStore(context).claimAppOpen(day) } }.map { it.await() }
            }
            assertEquals("0", claims.filterNotNull().single().bucket)
            assertNull(SettingsStore(context).claimAppOpen(day))
            assertEquals("1", settings.claimAppOpen(day + 1)?.exactDay)
            assertNull(settings.claimAppOpen(day))
            assertEquals("7", settings.claimAppOpen(day + 7)?.exactDay)
            assertEquals("", settings.claimAppOpen(day + 8)?.exactDay)
            assertEquals("30", settings.claimAppOpen(day + 30)?.exactDay)
            settings.setDiagnosticsEnabled(false)
            assertNull(settings.claimAppOpen(day + 31))
            settings.setDiagnosticsEnabled(true)
            val fresh = settings.claimAppOpen(day + 31)
            assertEquals("0", fresh?.bucket)
            assertNotEquals(claims.filterNotNull().single().week, fresh?.week)
        } finally { settings.setDiagnosticsEnabled(false) }
    }
}
