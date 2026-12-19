package com.piyushdoorwar.ahaarly.ui.update

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateCopy
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateState
import com.piyushdoorwar.ahaarly.core.update.UpdateRequirement
import com.piyushdoorwar.ahaarly.ui.components.appMotionDuration
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** UP-13: Play's consent and full-screen flows report back here. */
@Composable
internal fun rememberPlayUpdateLauncher(updates: UpdateViewModel): ActivityResultLauncher<IntentSenderRequest> =
    rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        updates.onFlowResult(result.resultCode)
    }

/** UP-13 3: the quiet banner at the top of the main screen; bordered card, no shadow (DESIGN.md). */
@Composable
fun UpdateBanner(updates: UpdateViewModel, modifier: Modifier = Modifier) {
    val state by updates.banner.collectAsStateWithLifecycle()
    val launcher = rememberPlayUpdateLauncher(updates)
    val colors = LocalAhaarlyColors.current
    val duration = appMotionDuration(150)
    AnimatedVisibility(visible = state !is PlayUpdateState.Idle, modifier = modifier,
        enter = if (duration == 0) EnterTransition.None else fadeIn(tween(duration)),
        exit = if (duration == 0) ExitTransition.None else fadeOut(tween(duration))) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(AhaarlySpacing.l), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                val current = state
                val title = if (current is PlayUpdateState.Ready) PlayUpdateCopy.READY else PlayUpdateCopy.AVAILABLE
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                when (current) {
                    is PlayUpdateState.Downloading -> {
                        val progress = current.progress
                        if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent, trackColor = colors.border)
                        else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(),
                            color = colors.accent, trackColor = colors.border)
                    }
                    is PlayUpdateState.Failed -> Text(current.message, style = MaterialTheme.typography.bodyMedium, color = colors.warning)
                    else -> Unit
                }
                if (current !is PlayUpdateState.Downloading) {
                    Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        val primary = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
                        when (current) {
                            is PlayUpdateState.Available -> {
                                Button(onClick = { updates.update(launcher) }, colors = primary, shape = MaterialTheme.shapes.medium) { Text("Update") }
                                TextButton(onClick = updates::later) { Text("Later", color = colors.accent) }
                            }
                            is PlayUpdateState.Ready ->
                                Button(onClick = updates::restart, colors = primary, shape = MaterialTheme.shapes.medium) { Text("Restart") }
                            is PlayUpdateState.Failed ->
                                Button(onClick = { updates.update(launcher) }, colors = primary, shape = MaterialTheme.shapes.medium) { Text("Try again") }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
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
            updates.updateRequired(launcher) { runCatching { context.startActivity(updates.playStoreIntent()) } }
        }, colors = primary, shape = MaterialTheme.shapes.medium) { Text("Update") }
    }
}
