package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.ModelTier

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalConfiguration
import com.piyushdoorwar.ahaarly.ui.components.IconTile
import com.piyushdoorwar.ahaarly.ui.components.InteractiveCard
import com.piyushdoorwar.ahaarly.ui.components.PinnedPageBar
import com.piyushdoorwar.ahaarly.ui.components.pageBand
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.auth.SignedInAccount
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.UsageRow
import com.piyushdoorwar.ahaarly.ui.components.RefreshActionIcon
import com.piyushdoorwar.ahaarly.ui.components.HeaderIcon
import com.piyushdoorwar.ahaarly.ui.components.SelectField
import com.piyushdoorwar.ahaarly.ui.components.TooltipIconButton
import com.piyushdoorwar.ahaarly.ui.components.PrimaryButton
import com.piyushdoorwar.ahaarly.ui.components.ScreenContentWidth
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateUiState
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun AppUpdates(updates: UpdateViewModel, openIntent: (Intent) -> Unit) {
    val about by updates.about.collectAsStateWithLifecycle()
    val update by updates.state.collectAsStateWithLifecycle()
    val colors = LocalAhaarlyColors.current
    val state = update
    // UP-03a: one Version row with the status beneath and a refresh icon for the manual check.
    val status = if (about.checking) "Checking for updates…" else if (about.status.startsWith("Couldn't check")) about.status else when (state) {
        UpdateUiState.Hidden -> if (about.checking) "Checking for updates…" else about.status
        is UpdateUiState.Available -> "Ahaarly ${state.release.version} is available"
        is UpdateUiState.NeedsPermission -> "Allow Ahaarly to install its update, then return here."
        is UpdateUiState.Downloading -> "Downloading Ahaarly ${state.release.version}…"
        is UpdateUiState.Installing -> "Confirm the update in the Android prompt."
        is UpdateUiState.Failed -> state.message
    }
    val canCheck = state is UpdateUiState.Hidden || state is UpdateUiState.Available ||
        (state is UpdateUiState.Failed && !state.canRetry)

    Column(verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.s)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Version ${about.version}", style = MaterialTheme.typography.labelLarge)
                Text(status, style = MaterialTheme.typography.bodyMedium,
                    color = if (state is UpdateUiState.Failed) colors.warning else colors.muted)
            }
            RefreshActionIcon("Check for updates", "Checking for updates", about.checking,
                enabled = canCheck, tint = colors.muted, onClick = updates::checkManually)
        }
        when (state) {
            is UpdateUiState.Available -> PrimaryButton(updates::update, Modifier.fillMaxWidth()) { Text("Download and install") }
            is UpdateUiState.NeedsPermission -> PrimaryButton({ openIntent(updates.permissionSettingsIntent()) },
                Modifier.fillMaxWidth()) { Text("Allow installs") }
            is UpdateUiState.Downloading -> LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            is UpdateUiState.Failed -> if (state.canRetry) {
                PrimaryButton(updates::update, Modifier.fillMaxWidth()) { Text("Try again") }
            }
            else -> Unit
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.m),
        ) {
            Text("Check for updates automatically", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            // LK-31: shows the saved value; locked while a save runs so a second tap cannot race it.
            Switch(checked = about.automatic, onCheckedChange = updates::setAutomatic, enabled = !about.savingAutomatic)
        }
        val automaticNote = if (about.savingAutomatic) "Saving…" else about.automaticError
        if (automaticNote != null) Text(automaticNote,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = if (about.savingAutomatic) colors.muted else colors.warning,
            style = MaterialTheme.typography.bodySmall)
    }
}
