package com.piyushdoorwar.ahaarly.ui.privacy

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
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
import com.piyushdoorwar.ahaarly.ui.components.safeOpenUrl
import com.piyushdoorwar.ahaarly.ui.components.safeStartActivity
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTheme
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** HC-02 / RL-16: the in-app privacy page, also shown by Health Connect as the rationale. */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AhaarlyTheme {
                PrivacyScreen(onBack = { finish() }, onOpenSite = {
                    safeOpenUrl(PRIVACY_URL)
                }, onOpenDeletion = {
                    safeOpenUrl("https://ahaarly.com/delete-account")
                })
            }
        }
    }

    private companion object {
        const val PRIVACY_URL = "https://ahaarly.com/privacy/"
    }
}

@Composable
private fun PrivacyScreen(onBack: () -> Unit, onOpenSite: () -> Unit, onOpenDeletion: () -> Unit) {
    val colors = LocalAhaarlyColors.current
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .padding(horizontal = AhaarlySpacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            HeaderIcon(AppIcons.back, "Back", onBack)
            Text("Privacy", style = MaterialTheme.typography.titleLarge, color = colors.ink)
        }
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(vertical = AhaarlySpacing.m),
            verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.xl)) {
        TextButton(onClick = onOpenSite) { Text("Full privacy policy", color = colors.accent) }
        listOf(
            "Dashboard and drinks" to "You can connect the dashboard to read steps, nutrition and hydration from Health Connect. Dashboard totals stay on your device and are not sent to Claude. Ahaarly can also write the drinks you approve if you turn on hydration sync.",
            "Why Health Connect" to "Ahaarly saves approved nutrition to Health Connect. With read permission, it can read the selected day and verify its writes. Body and activity data (weight, height, steps, active calories burned) is off until you allow Health Connect during setup or from Settings > Permissions, which turns sharing on, or you turn a kind on in Settings > Health Connect. You can turn each kind off there at any time. Anthropic (Claude) gets per-day summaries only when a chat needs them. Older data may be unavailable.",
            "Automatic calorie goal" to "With the automatic calorie goal on, Ahaarly reads weight, height, steps and active calories on this phone to work out the goal. These readings and your Profile weight and height are not sent to Ahaarly. Only the resulting number reaches Claude: in ordinary chats only when those kinds are shared with Claude, and for meal planning always, with your protein target, even when they are not. If you have typed a target but never chosen Automatic or Fixed, Ahaarly also reads them to check whether both targets can be worked out, and switches you to Automatic when they can.",
            "On your phone" to "Your chats, photos, food and drink entries, and saved foods are stored privately on your phone, along with the last credit balance summary for your account, which is removed when you sign out. Android system backup is off. You can export a backup in Settings. If the app's data on your phone is damaged and you restore a backup, the damaged copy stays in the app's private storage for 30 days and is then deleted. When you restore any backup, a copy of the data it replaces, without photos, stays in the same private storage for 7 days so that you can undo the restore, and is then deleted.",
            "Google sign-in" to "Ahaarly's server on AWS stores your Google account ID, email, name and profile picture link, any basic profile details you enter, onboarding and sign-in records, and hashes of session tokens. This installation's food log is tied to the first verified account that signs in. Sign out on all phones, in Settings, ends every sign-in on your account. A phone that is offline is signed out when it next goes online. Food logs stay on each phone.",
            "Camera and barcode lookups" to "The camera is active while its photo or scanner panel is open. Barcode frames and barcodes found in chat photos are decoded on this phone. When Ahaarly needs to check the catalog, it sends the barcode with your session to the server. The server checks Ahaarly’s reviewed product catalog and keeps aggregate lookup counts. Missing catalog barcodes may be counted in an anonymous, bounded seven-day aggregate for catalog sourcing, without an account or individual lookup history. A match in My Foods records a count without sending the barcode. If you explicitly choose Search the web after a catalog miss or outage, the barcode and product research instructions go through Ahaarly's hosted AI service to Anthropic; search may use credits.",
            "Google Drive backup" to "If you connect Google Drive, Ahaarly copies changes to chats, food and drink entries, My Foods, profile, settings and photos into its hidden Drive storage within minutes when online, including on mobile data after the first automatic backup. The first automatic backup waits for unmetered data; Back up now can use mobile data. Photos follow your in-app retention setting; older restore points may retain copies until they expire. Backups exclude sign-in tokens and Health Connect records and device-specific synchronization state. Ahaarly adds no encryption to these copies. Disconnecting stops new backups. To remove existing copies, use Delete backups from Drive in Backup settings.",
            "Sent to Anthropic" to "Text and photos you send, About me, and your saved foods go to Ahaarly's API with your Ahaarly session and are forwarded to Anthropic's API by Ahaarly's hosted service so Claude can estimate nutrition. You do not provide an Anthropic API key. Claude can also look up your food log and the body and activity data you share. Ahaarly retains request usage metadata, not request or response content.",
            "App integrity checks (Google Play version)" to "When the app installed from Google Play sends an AI request, redeems a voucher or sends a credit purchase to Ahaarly, it asks Google Play on your phone to confirm that it is the genuine Ahaarly app from Google Play on a genuine Android device. To answer, Google Play collects information about the app and your device, under Google's own terms. The app sends the encrypted answer to Ahaarly's server, which asks Google to read it and keeps only the result (for example whether the app was recognised, whether the device passed Google's checks, the action and the time) with your account for 90 days, to detect misuse of AI credits, vouchers and purchases. Ahaarly does not keep the encrypted answer, does not use it to track you, and does not currently block or limit anything because of it. These records are deleted with your account. The version of Ahaarly from the Ahaarly website does not use this check.",
            // BL-72: the Credit purchases section of the published policy, word for word.
            "Credit purchases (Google Play version)" to "When you buy credits in the app installed from Google Play, Google Play handles the payment and Ahaarly never sees your card, UPI or bank details. The app gives Google Play a random-looking reference for your Ahaarly account (not your email) so the purchase can be matched to your account. Ahaarly's server asks Google Play to confirm each purchase and stores: the pack, the credits added, the order number, the amount and currency paid, your billing country, the times of the purchase, any refund or reversal and its reason given by Google, and a one-way hash of the purchase token. The operator can see these with your account. We use them to add and remove credits, to handle refunds and to keep accounts and tax records. When you delete your account, the link between these records and you is removed, and the records are kept without it for 8 years after the end of the financial year of the purchase, then deleted.",
            "Dictation" to "Android turns speech into text. If on-device dictation is unavailable, you can choose a speech service that may process audio online. Ahaarly saves the text you send as a message.",
            "Packaged products" to "After you confirm a food log, a complete packaged product read from its label, or found through a web search in chat, is saved to My Foods automatically. Turn off Save packaged foods to My Foods in Settings to save only when you choose. Share new products with Ahaarly is on by default. While it is on, with no separate notice, eligible new label products saved to My Foods automatically send barcode, name, brand, pack size, label nutrition and reading and capture method for catalog review. Turn off sharing in Settings at any time. A food found through a web search in chat and saved to My Foods is sent the same way once it has a barcode: barcode, name, brand, pack size, nutrition, the page address and whether that page showed the barcode; values you changed are not sent as the page's. A web result from a barcode search is shared only after explicit review. The catalog contribution excludes photos, the amount eaten, time, meal and notes. Your account ID is removed from the draft after review.",
            "Reporting AI replies" to "Only when you tap Send report, Ahaarly receives the selected reply, its readable proposal summary, reason, optional comment and model, prompt and app versions. Other messages, photos, logs and credentials are not included. Your account link is removed when the report is reviewed; the report is deleted 180 days after review.",
            "Diagnostics and usage" to "On by default, with a switch in Settings. When enabled, Ahaarly sends an anonymous random install ID (unlinked from your Google account), app and Android version, feature and Health Connect data-kind usage counts (never values), error and reason codes (for a failed Claude request, also whether the fast or deep model tier was used), and crash stack traces to Ahaarly's Cloudflare Worker, retained for up to 90 days and viewed in Cloudflare and Grafana Cloud. The Worker also records the country Cloudflare derives from the connection; the IP address itself, city, region and coordinates are not stored in diagnostics. On app open, diagnostics also include the device maker and model, app language (not region), and whether the device is a phone or tablet. Food and drink names, chat messages, photos, barcodes, Health Connect values, profile notes, Google email, session tokens, and provider credentials are never included. Enabled diagnostics also record fixed onboarding milestones (sign-in, hosted-AI introduction seen, first message, first food log, Health Connect permission observed, first drink and first saved food) using the same anonymous install ID, not account details or credentials. Each is claimed once locally per diagnostics consent period. App-open diagnostics include a coarse age bucket since the first enabled open, its UTC cohort week and an exact day 1, 7 or 30 return marker when applicable. One open is claimed per UTC day; the exact first-open date stays on the device and the local age checkpoint is cleared when diagnostics are turned off. Turning it off stops collection, deletes queued events on your phone, and resets the install ID and milestone claims. To improve AI reliability, enabled diagnostics also send fixed skill, outcome, model and prompt version categories, counts of requests and corrections, elapsed time, token totals and estimated AI cost. Review actions are counted separately; they do not indicate a model error. Learning records have no install ID or device dimensions when stored and contain no conversation contents. An app-private, non-backed-up checkpoint holds local hashed correlation keys and estimated cost totals to match retries and reviews after restart. Entries expire after seven days and are pruned on startup or the next receipt operation; neither the keys nor their hashes are uploaded. Turning diagnostics off deletes this checkpoint. Explicit reports remain separate.",
            "Android app exits" to "When diagnostics are enabled, Android-recorded unresponsive app (ANR) and low-memory exit counts are reported by prior app version and last known screen area when available. No process ID, raw exit time, system trace, description or memory measurements are sent. Turning diagnostics off clears the local exit checkpoint and stops this reporting.",
            "Server account counts" to "Separately from optional app diagnostics, the server reports only global aggregate counts of accounts, new registrations and accounts active in the last 1, 7 and 30 days to the existing telemetry service. No account identifier, individual activity record, installation link or location is included in those counts.",
            "Update check" to "The website APK reads a small version file from Ahaarly about once a day. You can turn off automatic checks. Google Play installs receive updates through Google Play. The app has no ads and no third-party advertising or tracking SDKs.",
        ).forEach { (title, body) ->
            Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.body)
            }
        }
        TextButton(onClick = onOpenDeletion) { Text("Request account deletion", color = colors.danger) }
        }
    }
}
