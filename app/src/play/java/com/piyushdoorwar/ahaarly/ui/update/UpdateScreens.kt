package com.piyushdoorwar.ahaarly.ui.update

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateCopy
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateState
import com.piyushdoorwar.ahaarly.core.update.UpdateRequirement
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** UP-13, UP-14: Play's full-screen update reports back here. */
@Composable
internal fun rememberPlayUpdateLauncher(updates: UpdateViewModel): ActivityResultLauncher<IntentSenderRequest> =
    rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        updates.onFlowResult(result.resultCode)
    }

/**
 * UP-14 2, 3: a newer version from Play takes the place of the app until it is installed.
 * Returns true when it drew the Update Ahaarly screen, so the caller draws nothing else.
 */
@Composable
fun RequiredUpdateGate(updates: UpdateViewModel): Boolean {
    val state by updates.state.collectAsStateWithLifecycle()
    val required = state as? PlayUpdateState.Required ?: return false
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    val launcher = rememberPlayUpdateLauncher(updates)
    val openListing = { runCatching { context.startActivity(updates.playStoreIntent()) }; Unit }
    LaunchedEffect(required) {
        if (required.autoStart) updates.update(launcher, serverRequired = false, openListing = {})
    }
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(AhaarlySpacing.l),
        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = ScreenContentWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Text(PlayUpdateCopy.TITLE, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = colors.ink)
            Text(PlayUpdateCopy.BODY, style = MaterialTheme.typography.bodyLarge, color = colors.muted)
            required.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.warning) }
            val primary = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
            Button(onClick = { updates.update(launcher, serverRequired = false, openListing = openListing) },
                modifier = Modifier.fillMaxWidth(), colors = primary, shape = MaterialTheme.shapes.medium) { Text("Update") }
        }
    }
    return true
}

/**
 * UP-10, UP-13 4: a server-required update runs Play's immediate flow, or opens the Play listing
 * when Play cannot offer one yet. No flavor installs an APK itself.
 */
@Composable
fun UpdateRequiredNotice(updates: UpdateViewModel, requirement: UpdateRequirement, detail: String) {
    val context = LocalContext.current
    val colors = LocalAhaarlyColors.current
    val launcher = rememberPlayUpdateLauncher(updates)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Text("Update required", style = MaterialTheme.typography.titleMedium, color = colors.ink)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        val primary = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
        Button(onClick = {
            updates.update(launcher, serverRequired = true) { runCatching { context.startActivity(updates.playStoreIntent()) } }
        }, colors = primary, shape = MaterialTheme.shapes.medium) { Text("Update") }
    }
}
