package com.piyushdoorwar.ahaarly.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** QR-01: waits for the next minute, or less when the phone's time or time zone is changed meanwhile. */
suspend fun Context.nextMinuteOrClockChange() {
    val changed = CompletableDeferred<Unit>()
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { changed.complete(Unit) }
    }
    val changes = IntentFilter(Intent.ACTION_TIME_CHANGED).apply { addAction(Intent.ACTION_TIMEZONE_CHANGED) }
    // Both are protected broadcasts that only Android can send.
    applicationContext.registerReceiver(receiver, changes, Context.RECEIVER_NOT_EXPORTED)
    try {
        withTimeoutOrNull(60_000 - System.currentTimeMillis() % 60_000) { changed.await() }
    } finally {
        applicationContext.unregisterReceiver(receiver)
    }
}
