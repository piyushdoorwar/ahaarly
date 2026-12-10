package com.piyushdoorwar.ahaarly.core.auth

/** PB-10: backend provides a delta in seconds. */
internal object RateLimitMessage {
    fun seconds(header: String?): Long? =
        header?.trim()?.toLongOrNull()?.takeIf { it in 1..86_400 }

    fun text(seconds: Long?): String = when {
        seconds == null || seconds !in 1..86_400 -> "Too many requests. Try again shortly."
        seconds < 60 -> "Too many requests. Try again in $seconds second" + if (seconds == 1L) "." else "s."
        else -> {
            val minutes = (seconds + 59) / 60
            "Too many requests. Try again in $minutes minute" + if (minutes == 1L) "." else "s."
        }
    }
}
