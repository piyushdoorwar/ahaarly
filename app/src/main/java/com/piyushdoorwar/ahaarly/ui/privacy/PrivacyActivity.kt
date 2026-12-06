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
                })
            }
        }
    }

    private companion object {
        const val PRIVACY_URL = "https://ahaarly.piyushdoorwar.com/privacy/"
    }
}

@Composable
private fun PrivacyScreen(onOpenSite: () -> Unit) {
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
            "Why Health Connect" to "Ahaarly writes the food you confirm to Health Connect as nutrition records, so your other health apps can see it. It asks only to write nutrition and never reads any Health Connect data.",
            "On your phone" to "Your chats, photos, food entries and saved foods stay in the app's private storage. Android backup is off; you can export a backup file yourself.",
            "Sent to Anthropic" to "Text and photos you send go to Anthropic's API with your own API key, so Claude can estimate nutrition. The key is encrypted on the phone and never sent anywhere else.",
            "Update check" to "About once a day the app reads a small version file from the Ahaarly website. No analytics, no ads, no backend.",
        ).forEach { (title, body) ->
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.body)
        }
        TextButton(onClick = onOpenSite) { Text("Full privacy policy", color = colors.primary) }
    }
}
