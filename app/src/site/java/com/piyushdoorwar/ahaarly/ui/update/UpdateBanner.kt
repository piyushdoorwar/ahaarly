package com.piyushdoorwar.ahaarly.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.piyushdoorwar.ahaarly.core.update.UpdateRequirement
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** UP-12: no update banner in the site APK; updates come from Google Play. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun UpdateBanner(updates: UpdateViewModel, modifier: Modifier = Modifier) = Unit

/** UP-10, UP-12: a server-required update opens ahaarly.com; no flavor installs an APK itself. */
@Composable
fun UpdateRequiredNotice(updates: UpdateViewModel, requirement: UpdateRequirement, detail: String) {
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Text("Update required", style = MaterialTheme.typography.titleMedium, color = colors.ink)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        TextButton(onClick = { runCatching { context.startActivity(updates.siteIntent()) } }) {
            Text("Open ahaarly.com", color = colors.accent)
        }
    }
}
