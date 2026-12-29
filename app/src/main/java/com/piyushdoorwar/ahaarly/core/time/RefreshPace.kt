package com.piyushdoorwar.ahaarly.core.time

/**
 * QR-13: when a background refresh may ask the server again. Something answered within the last minute is
 * not asked for again, and a failed refresh waits longer each time, up to 15 minutes. A refresh the user
 * asks for never looks here. [key] is whose answer it is: another account starts afresh.
 */
class RefreshPace(private val now: () -> Long = System::currentTimeMillis) {
    private var key: String? = null
    private var at = 0L
    private var failures = 0

    @Synchronized fun due(key: String): Boolean {
        if (key != this.key) return true
        val waited = now() - at
        // A clock that was set back must not hold a refresh for ever.
        return waited < 0 || waited >= if (failures == 0) FRESH_MS else backoff(failures)
    }

    @Synchronized fun answered(key: String) { this.key = key; at = now(); failures = 0 }

    @Synchronized fun failed(key: String) {
        failures = if (key == this.key) failures + 1 else 1
        this.key = key
        at = now()
    }

    companion object {
        const val FRESH_MS = 60_000L
        const val LONGEST_MS = 15 * 60_000L
        fun backoff(failures: Int): Long = (FRESH_MS shl (failures - 1).coerceIn(0, 4)).coerceAtMost(LONGEST_MS)
    }
}
