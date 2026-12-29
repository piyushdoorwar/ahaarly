package com.piyushdoorwar.ahaarly.core.privacy

/** SEC-13: how long the app may be in the background before it asks again. */
enum class LockAfter(val key: String, val label: String, val millis: Long) {
    IMMEDIATELY("immediately", "Immediately", 0), ONE_MINUTE("1m", "1 minute", 60_000), FIVE_MINUTES("5m", "5 minutes", 300_000);

    companion object {
        fun of(key: String?): LockAfter = entries.firstOrNull { it.key == key } ?: ONE_MINUTE
    }
}

/**
 * SEC-13: when the app lock covers the app. One per process, so a new process (a cold start) begins
 * locked. The times come from a clock that does not follow the wall clock. Not thread-safe: the main
 * thread only.
 */
class AppLock(private val now: () -> Long) {
    /** Null until the setting is read: nothing of the app may be drawn before that. */
    var locked: Boolean? = null
        private set
    var on = false
        private set
    private var after = LockAfter.ONE_MINUTE
    private var since: Long? = null
    private var visible = false

    /** The phone's own prompt is up. It can put this app in the background, which must not lock it again. */
    var asking = false
        private set

    fun setting(on: Boolean, after: LockAfter) {
        this.on = on
        this.after = after
        // First read in this process is a cold start; turning it on in Settings locks nothing yet.
        locked = if (!on) false else locked ?: true
    }

    fun shown() {
        visible = true
        if (!asking) evaluate()
    }

    fun hidden() {
        visible = false
        if (since == null) since = now()
    }

    /** The app was closed, though its process may live on: the next opening is a cold start. */
    fun closed() {
        if (on) locked = true
        since = null
    }

    fun ask(): Boolean = !asking.also { asking = true }

    fun answered(passed: Boolean) {
        asking = false
        if (passed) {
            since = null
            locked = false
        } else if (visible) evaluate()
    }

    /** Whether the app will ask at [LockAfter] once shown again; the windows are blanked meanwhile. */
    fun locksWhenShown(): Boolean = on && (locked != false || since?.let { now() - it >= after.millis } == true)

    private fun evaluate() {
        if (locksWhenShown()) locked = true
        since = null
    }
}
