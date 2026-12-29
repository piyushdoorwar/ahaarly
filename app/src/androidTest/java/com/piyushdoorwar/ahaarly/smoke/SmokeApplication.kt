package com.piyushdoorwar.ahaarly.smoke

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.AppContainer
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.core.auth.*
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.core.onboarding.OnboardingProgress
import com.piyushdoorwar.ahaarly.ui.onboarding.TermsAsset
import com.piyushdoorwar.ahaarly.data.auth.GoogleIdTokenOutcome
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.secure.SessionStore
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.HealthSyncGateway
import androidx.health.connect.client.records.NutritionRecord
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

/** Test APK only. Normal activity, view models, navigation, repositories and authentication state machine. */
class SmokeApplication : AhaarlyApp() {
    internal val exportedFile get() = File(cacheDir, "navigation-smoke-backup.json")
    private val user = RemoteUserSummary("00000000-0000-0000-0000-000000000001",
        "smoke@example.invalid", "Smoke User", seenNotices = listOf(AuthConfig.NOTICE_HOSTED_AI,
            AuthConfig.NOTICE_QUICK_ENTRY, AuthConfig.NOTICE_NUTRITION_PROMPT), googleSubjectHash = "0".repeat(64))
    private val sessionValue = "invented-smoke-session"
    override fun createContainer(): AppContainer {
        AeadConfig.register()
        val wrapping = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, RegistryConfiguration.get())
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        return AppContainer(this,
            authTransport = { url -> FakeConnection(url) },
            requestGoogleIdToken = { _, _ -> GoogleIdTokenOutcome.Success("invented-google-fixture") },
            writeHealth = SmokeHealth(),
            claudeService = ClaudeService(loadTool = { error("Unexpected Claude tool") }, connect = { error("Unexpected Claude call") }),
            sessionStore = SessionStore(this, { wrapping }, { wrapping }),
            startBackground = false,
            exportContract = object : ActivityResultContract<String, Uri?>() {
                override fun createIntent(context: Context, input: String): Intent = error("No system picker in smoke tests")
                override fun parseResult(resultCode: Int, intent: Intent?): Uri? = null
                override fun getSynchronousResult(context: Context, input: String) =
                    SynchronousResult<Uri?>(Uri.fromFile(exportedFile))
            })
    }

    override fun onCreate() {
        super.onCreate()
        runBlocking {
            container.sessions.clear()
            container.settings.clearAccount()
            container.telemetry.setDiagnosticsEnabled(false)
            container.settings.markNutritionPromptSeen()
            // Spec 39: these flows test navigation and persistence, not setup. Terms accepted and the guided
            // setup finished (a returning install), so sign-in lands on Chat. Setup has its own tests.
            container.settings.acceptTerms(TermsAsset.version(this@SmokeApplication), System.currentTimeMillis())
            container.settings.saveOnboarding(OnboardingProgress().startingAfterTerms().finish())
            // DH-28: the water reminder question is not part of the navigation flows tested here.
            container.settings.markWaterReminderAsked()
        }
        exportedFile.delete()
    }

    private inner class FakeConnection(url: URL) : HttpURLConnection(url) {
        private val body = ByteArrayOutputStream()
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getOutputStream() = body
        override fun getResponseCode(): Int = when (url.path) {
            "/api/v1/auth/google", "/api/v1/me", "/api/v1/me/profile", "/api/v1/catalog/capabilities",
            "/api/v1/me/deletion-request" -> 200
            "/api/v1/auth/logout", "/api/v1/auth/logout-all" -> 204
            else -> error("Unexpected smoke backend path: ${url.path}")
        }
        override fun getInputStream() = when (url.path) {
            "/api/v1/auth/google" -> {
                check(body.toString("UTF-8").contains("invented-google-fixture"))
                Json.encodeToString(GoogleSignInResult(sessionValue, "2027-01-01T00:00:00Z", true, user))
            }
            "/api/v1/me", "/api/v1/me/profile" -> Json.encodeToString(user)
            "/api/v1/catalog/capabilities" -> """{"canSeed":false}"""
            "/api/v1/me/deletion-request" -> """{"reference":"SMOKE-1","requestedAt":"2026-12-12T00:00:00Z"}"""
            else -> error("Unexpected smoke response")
        }.byteInputStream()
    }
}

private class SmokeHealth : HealthSyncGateway {
    override val writePermission = "nutrition-write"
    override val readPermission = "nutrition-read"
    override val hydrationWritePermission = "hydration-write"
    override val ownPackageName = "com.example.smoke"
    override fun availability() = HealthConnectGateway.Availability.UNAVAILABLE
    override suspend fun grantedPermissions() = emptySet<String>()
    override suspend fun hasWritePermission() = false
    override suspend fun write(items: List<FoodItem>): List<String> = error("Unexpected Health Connect write")
    override suspend fun delete(clientId: String): Unit = error("Unexpected Health Connect delete")
    override suspend fun readRange(start: Instant, end: Instant): List<NutritionRecord> = error("Unexpected Health Connect read")
    override suspend fun writeDrink(drink: DrinkEntry): Unit = error("Unexpected hydration write")
    override suspend fun deleteDrink(id: String): Unit = error("Unexpected hydration delete")
}
