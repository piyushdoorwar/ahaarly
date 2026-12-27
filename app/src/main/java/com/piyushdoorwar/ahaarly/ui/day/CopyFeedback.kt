package com.piyushdoorwar.ahaarly.ui.day

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import kotlinx.coroutines.CancellationException

internal const val COPY_IN_FLIGHT = "copying"
internal const val COPY_FAILED = "copy_failed"

internal enum class CopyAttemptResult { CONFIRMED, FAILED, UNCERTAIN, UNAVAILABLE }

/** SEC-15: hidden from the system's clipboard preview unless the caller says the text is not private. */
internal fun ahaarlyClip(text: String, sensitive: Boolean = true): ClipData =
    ClipData.newPlainText("Ahaarly", text).apply {
        if (sensitive) description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }

internal fun copyToClipboard(context: Context, text: String, sensitive: Boolean = true): Boolean {
    if (text.isBlank()) return false
    return try {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ahaarlyClip(text, sensitive))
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
    val recorded = try {
        finish(if (copied) "confirmed" else COPY_FAILED)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
    if (!recorded) return CopyAttemptResult.UNCERTAIN
    return if (copied) CopyAttemptResult.CONFIRMED else CopyAttemptResult.FAILED
}
