package com.piyushdoorwar.ahaarly.ui.components

import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.data.hasNetwork
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlySpacing
import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import com.piyushdoorwar.ahaarly.ui.theme.LocalAhaarlyColors
import kotlinx.coroutines.delay

internal const val OFFLINE_LINE = "No connection. Plain entries, saved foods and drinks still work."
internal const val OFFLINE_AFTER_MS = 2_000L

/** LT-16: follows the default network, so Search turns on again when the phone is back online. */
@Composable
internal fun rememberOnline(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(ConnectivityManager::class.java) }
    var online by remember(manager) { mutableStateOf(hasNetwork(context)) }
    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = true }
            override fun onLost(network: Network) { online = false }
        }
        manager?.registerDefaultNetworkCallback(callback)
        onDispose { manager?.unregisterNetworkCallback(callback) }
    }
    return online
}

/** UC-28: one line above a composer after two seconds without a connection; it leaves by itself. */
@Composable
internal fun OfflineLine(modifier: Modifier = Modifier, online: Boolean = rememberOnline()) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(online) {
        shown = false
        if (!online) { delay(OFFLINE_AFTER_MS); shown = true }
    }
    if (!shown) return
    val colors = LocalAhaarlyColors.current
    Row(modifier.padding(bottom = AhaarlySpacing.xs).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(AhaarlySpacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(AppIcons.info), null, Modifier.size(16.dp), tint = colors.muted)
        Text(OFFLINE_LINE, style = MaterialTheme.typography.labelMedium, color = colors.muted)
    }
}
