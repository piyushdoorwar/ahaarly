package com.piyushdoorwar.ahaarly.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

/** APP-13: open external activities/URLs safely on devices or profiles without a browser or handler. */
internal fun Context.safeStartActivity(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

internal fun Context.safeOpenUrl(url: String): Boolean =
    safeStartActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
