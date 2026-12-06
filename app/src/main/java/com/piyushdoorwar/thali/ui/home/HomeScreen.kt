package com.piyushdoorwar.thali.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.thali.core.time.DayBoundary
import com.piyushdoorwar.thali.ui.theme.LocalThaliColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** M0 placeholder: proves the theme and the day boundary are wired. Replaced by the day screen. */
@Composable
fun HomeScreen() {
    val colors = LocalThaliColors.current
    val today = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault())
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Thali", style = MaterialTheme.typography.titleLarge, color = colors.ink)
        Text(
            today.format(DateTimeFormatter.ofPattern("EEE, d MMM")),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
    }
}
