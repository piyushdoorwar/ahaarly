package com.piyushdoorwar.ahaarly.ui.home

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.ui.health.HealthCard
import com.piyushdoorwar.ahaarly.ui.health.HealthViewModel
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import com.piyushdoorwar.ahaarly.ui.update.UpdateBanner
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Placeholder home: proves theme, day boundary and the update banner. Replaced by the day screen. */
@Composable
fun HomeScreen(updates: UpdateViewModel, health: HealthViewModel, openIntent: (Intent) -> Unit) {
    val colors = LocalAhaarlyColors.current
    val updateState by updates.state.collectAsStateWithLifecycle()
    val today = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault())
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        UpdateBanner(
            state = updateState,
            onUpdate = updates::update,
            onLater = updates::later,
            onOpenPermission = { openIntent(updates.permissionSettingsIntent()) },
        )
        Text("Ahaarly", style = MaterialTheme.typography.titleLarge, color = colors.ink)
        Text(
            today.format(DateTimeFormatter.ofPattern("EEE, d MMM")),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        HealthCard(health)
    }
}
