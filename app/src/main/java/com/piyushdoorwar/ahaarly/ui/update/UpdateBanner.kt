package com.piyushdoorwar.ahaarly.ui.update

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors

/** UP-03: quiet banner, bordered card, no shadow (DESIGN.md). */
@Composable
fun UpdateBanner(
    state: UpdateUiState,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    onOpenPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAhaarlyColors.current
    AnimatedVisibility(visible = state !is UpdateUiState.Hidden, modifier = modifier) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val version = when (state) {
                    is UpdateUiState.Available -> state.release.version
                    is UpdateUiState.NeedsPermission -> state.release.version
                    is UpdateUiState.Downloading -> state.release.version
                    is UpdateUiState.Installing -> state.release.version
                    is UpdateUiState.Failed -> state.release.version
                    UpdateUiState.Hidden -> ""
                }
                Text("Ahaarly $version is available", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                when (state) {
                    is UpdateUiState.NeedsPermission -> Text(
                        "To update itself, Ahaarly needs permission to install apps. Allow it, then come back.",
                        style = MaterialTheme.typography.bodyMedium, color = colors.muted,
                    )
                    is UpdateUiState.Downloading -> LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.primary,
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        TextButton(onClick = onLater) { Text("Later", color = colors.primary) }
                    }
                }
            }
        }
    }
}
