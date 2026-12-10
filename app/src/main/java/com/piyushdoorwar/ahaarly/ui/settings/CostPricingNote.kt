package com.piyushdoorwar.ahaarly.ui.settings

import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.piyushdoorwar.ahaarly.core.usage.UsagePricing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

@Composable
internal fun CostPricingNote() {
    val context = LocalContext.current
    Text(UsagePricing.ESTIMATE_NOTE, color = LocalAhaarlyColors.current.muted,
        style = MaterialTheme.typography.bodySmall)
    Text("Current list rates checked ${UsagePricing.CHECKED_ON}; not historical invoices.",
        color = LocalAhaarlyColors.current.muted, style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, UsagePricing.CONSOLE_URL.toUri())) }) {
        Text("Open Anthropic console")
    }
}

@Composable
internal fun AiSetupCostNote() {
    val context = LocalContext.current
    Text(UsagePricing.SETUP_NOTE, style = MaterialTheme.typography.bodyMedium)
    TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, UsagePricing.PRICING_URL.toUri())) }) {
        Text("Anthropic pricing (USD)")
    }
}
