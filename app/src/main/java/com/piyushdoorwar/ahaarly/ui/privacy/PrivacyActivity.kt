package com.piyushdoorwar.ahaarly.ui.privacy

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTheme
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** HC-02 / RL-16: the in-app privacy page, also shown by Health Connect as the rationale. */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AhaarlyTheme {
                PrivacyScreen(onOpenSite = {
                    startActivity(Intent(Intent.ACTION_VIEW, PRIVACY_URL.toUri()))
                }, onOpenDeletion = {
                    startActivity(Intent(Intent.ACTION_VIEW, "https://ahaarly.piyushdoorwar.com/delete-account".toUri()))
                })
            }
        }
    }

    private companion object {
        const val PRIVACY_URL = "https://ahaarly.piyushdoorwar.com/privacy/"
    }
}

@Composable
private fun PrivacyScreen(onOpenSite: () -> Unit, onOpenDeletion: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Privacy", style = MaterialTheme.typography.titleLarge, color = colors.ink)
        listOf(
            "Dashboard and drinks" to "You can connect the dashboard to read steps, nutrition and hydration from Health Connect. Dashboard totals stay on your device and are not sent to Claude. Ahaarly can also write the drinks you approve if you turn on hydration sync.",
            "Why Health Connect" to "Ahaarly saves approved nutrition to Health Connect. With read permission, it can read the selected day and verify its writes. Body and activity data (weight, height, steps, active calories burned) is off until you turn each kind on. Anthropic (Claude) gets per-day summaries only when a chat needs them. Older data may be unavailable.",
            "On your phone" to "Your chats, photos, food and drink entries, and saved foods are stored privately on your phone. Android system backup is off. You can export a backup in Settings.",
            "Google sign-in" to "Ahaarly's server on AWS stores your Google account ID, email, name and profile picture link, any basic profile details you enter, onboarding and sign-in records, and hashes of session tokens. This installation's food log is tied to the first verified account that signs in.",
            "Camera and barcode lookups" to "The camera is active while its photo or scanner panel is open. Barcode frames are processed on this phone. When Ahaarly needs to check the catalog, it sends the barcode with your session to the server. The server checks Ahaarly’s reviewed product catalog and keeps aggregate lookup counts. A match in My Foods records a count without sending the barcode. If you explicitly choose Search the web after a catalog miss or outage, only the barcode and product research instructions go to Anthropic using your API key; search and token charges may apply.",
            "Google Drive backup" to "If you connect Google Drive, Ahaarly saves backups in its hidden Drive storage in your Google account. Copies can include chats, entries, photos and profile settings. Backup files exclude API keys, sign-in tokens and Health Connect records. Ahaarly adds no encryption to these copies. To remove them, use Delete backups from Drive in Backup settings.",
            "Sent to Anthropic" to "Text and photos you send, About me, and your saved foods go to Anthropic's API with your own API key, so Claude can estimate nutrition. Claude can also look up your food log and the body and activity data you share. The key is encrypted on the phone and never sent anywhere else.",
            "Dictation" to "Android turns speech into text. If on-device dictation is unavailable, you can choose a speech service that may process audio online. Ahaarly saves the text you send as a message.",
            "Catalog contributions" to "When you confirm a product from a label photo or cited web result and choose Save and share, Ahaarly sends its barcode, product details, nutrition values and source URL if applicable for review. The submission excludes your photo and food log. Your account ID is removed from the draft after review. You can turn sharing off in Settings.",
            "Reporting AI replies" to "Only when you tap Send report, Ahaarly receives the selected reply, its readable proposal summary, reason, optional comment and model, prompt and app versions. Other messages, photos, logs and API keys are not included. Your account link is removed when the report is reviewed; the report is deleted 180 days after review.",
            "Diagnostics and usage" to "On by default, with a switch in Settings. When enabled, Ahaarly sends an anonymous random install ID (unlinked from your Google account), app and Android version, feature and Health Connect data-kind usage counts (never values), error and reason codes (for a failed Claude request, also whether the fast or deep model tier was used), and crash stack traces to Ahaarly's Cloudflare Worker, retained for up to 90 days and viewed in Cloudflare and Grafana Cloud. Food and drink names, chat messages, photos, barcodes, Health Connect values, profile notes, Google email, session tokens, and your Anthropic API key are never included. Turning it off stops collection, deletes queued events on your phone, and resets the install ID.",
            "Update check" to "The website APK reads a small version file from Ahaarly about once a day. You can turn off automatic checks. Google Play installs receive updates through Google Play. The app has no ads and no third-party advertising or tracking SDKs.",
        ).forEach { (title, body) ->
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.body)
        }
        TextButton(onClick = onOpenDeletion) { Text("Request account deletion", color = colors.accent) }
        TextButton(onClick = onOpenSite) { Text("Full privacy policy", color = colors.accent) }
    }
}
