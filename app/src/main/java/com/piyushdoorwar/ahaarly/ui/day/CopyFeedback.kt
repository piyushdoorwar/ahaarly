package com.piyushdoorwar.ahaarly.ui.day

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

internal const val COPY_IN_FLIGHT = "copying"
internal const val COPY_FAILED = "copy_failed"

internal enum class CopyAttemptResult { CONFIRMED, FAILED, UNCERTAIN, UNAVAILABLE }

internal fun copyToClipboard(context: Context, text: String): Boolean {
    if (text.isBlank()) return false
    return try {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText("Ahaarly", text))
        true
    } catch (_: RuntimeException) {
        false
    }
}

/** LK-26: a reservation prevents duplicate side effects; a receipt is only truthful after a write. */
internal suspend fun runCopyAttempt(
    claim: suspend () -> Boolean,
    write: () -> Boolean,
    finish: suspend (String) -> Boolean,
): CopyAttemptResult {
    if (!claim()) return CopyAttemptResult.UNAVAILABLE
    val copied = try { write() } catch (_: RuntimeException) { false }
    if (!finish(if (copied) "confirmed" else COPY_FAILED)) return CopyAttemptResult.UNCERTAIN
    return if (copied) CopyAttemptResult.CONFIRMED else CopyAttemptResult.FAILED
}
