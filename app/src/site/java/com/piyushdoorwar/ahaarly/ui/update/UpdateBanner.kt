package com.piyushdoorwar.ahaarly.ui.update

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.components.appMotionDuration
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
import com.piyushdoorwar.ahaarly.core.update.UpdateRequirement
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** UP-03: quiet banner, bordered card, no shadow (DESIGN.md). */
@Composable
fun UpdateBanner(
    state: UpdateUiState,
    onUpdate: () -> Unit,
    onLater: (() -> Unit)?,
    onOpenPermission: () -> Unit,
    modifier: Modifier = Modifier,
    requiredFor: String? = null,
) {
    val colors = LocalAhaarlyColors.current
    val duration = appMotionDuration(150)
    AnimatedVisibility(visible = state !is UpdateUiState.Hidden, modifier = modifier,
        enter = if (duration == 0) EnterTransition.None else fadeIn(tween(duration)),
        exit = if (duration == 0) ExitTransition.None else fadeOut(tween(duration))) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(AhaarlySpacing.l), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                val version = when (state) {
                    is UpdateUiState.Available -> state.release.version
                    is UpdateUiState.NeedsPermission -> state.release.version
                    is UpdateUiState.Downloading -> state.release.version
                    is UpdateUiState.Installing -> state.release.version
                    is UpdateUiState.Failed -> state.release.version
                    UpdateUiState.Hidden -> ""
                }
                val title = if (requiredFor == null) "Ahaarly $version is available" else "Update required"
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                requiredFor?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted) }
                when (state) {
                    is UpdateUiState.NeedsPermission -> Text(
                        "To update itself, Ahaarly needs permission to install apps. Allow it, then come back.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.muted,
                    )
                    is UpdateUiState.Downloading -> LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.accent,
                        trackColor = colors.border,
                    )
                    is UpdateUiState.Installing -> Text(
                        "Confirm the update in the Android prompt.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.muted,
                    )
                    is UpdateUiState.Failed -> Text(state.message, style = MaterialTheme.typography.bodyMedium, color = colors.warning)
                    else -> Unit
                }
                if (state !is UpdateUiState.Downloading) {
                    Row(horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
                        val primary = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
                        when (state) {
                            is UpdateUiState.NeedsPermission ->
                                Button(onClick = onOpenPermission, colors = primary, shape = MaterialTheme.shapes.medium) { Text("Allow installs") }
                            is UpdateUiState.Installing -> Unit
                            is UpdateUiState.Failed -> if (state.canRetry) {
                                Button(onClick = onUpdate, colors = primary, shape = MaterialTheme.shapes.medium) { Text("Try again") }
                            }
                            else ->
                                Button(onClick = onUpdate, colors = primary, shape = MaterialTheme.shapes.medium) { Text("Update") }
                        }
                        if (onLater != null) TextButton(onClick = onLater) { Text("Later", color = colors.accent) }
                    }
                }
            }
        }
    }
}

/** UP-10: required updates use the same installer regardless of where they are discovered. */
@Composable
fun UpdateRequiredNotice(updates: UpdateViewModel, requirement: UpdateRequirement, detail: String) {
    val context = LocalContext.current
    val state by updates.state.collectAsStateWithLifecycle()
    val about by updates.about.collectAsStateWithLifecycle()
    if (state.release?.let { requirement.accepts(it.appVersion) } == true) {
        UpdateBanner(state, updates::update, onLater = null,
            onOpenPermission = { context.startActivity(updates.permissionSettingsIntent()) }, requiredFor = detail)
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
            Text("Update required", style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
            if (about.checking) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                if (about.status.startsWith("Couldn't check") || about.status.startsWith("Update required")) {
                    Text(about.status, style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = updates::checkManually) { Text("Check for updates") }
            }
        }
    }
}
