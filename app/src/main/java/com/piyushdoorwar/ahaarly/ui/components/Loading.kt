package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlinx.coroutines.delay

/** UC-26: nothing new is drawn for this long, because most reads are over by then. */
internal const val LOADING_QUIET_MILLIS = 400L

/** UC-26: past this, the page says that it is still trying and offers a way out. */
internal const val LOADING_SLOW_MILLIS = 10_000L
internal const val LOADING_SLOW = "Still loading. Check your connection."

/** UC-26: after ten seconds of the same work, one line with Retry, or Cancel where the work can be cancelled. */
@Composable
internal fun SlowLoading(action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(LOADING_SLOW_MILLIS); slow = true }
    if (!slow) return
    Column(modifier) {
        Text(LOADING_SLOW, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = LocalAhaarlyColors.current.muted,
            style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onAction) { Text(action) }
    }
}

/** UC-26: still blocks the size of what will stand there, after a quiet 400 ms. TalkBack hears [page] once. */
@Composable
internal fun LoadingBlocks(page: String, heights: List<Dp>, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(LOADING_QUIET_MILLIS); late = true }
    if (!late) return
    val color = LocalAhaarlyColors.current.surfaceRaised
    Column(modifier.fillMaxWidth().semantics { contentDescription = "Loading $page"; liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(AhaarlySpacing.m)) {
        onRetry?.let { SlowLoading("Retry", it) }
        heights.forEach { Box(Modifier.fillMaxWidth().height(it).background(color, MaterialTheme.shapes.large)) }
    }
}

/** UC-26: a list that is still loading shows three rows. */
internal val LoadingRows: List<Dp> = List(3) { 72.dp }
