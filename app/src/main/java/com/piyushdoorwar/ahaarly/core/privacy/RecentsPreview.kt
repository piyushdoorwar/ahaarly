package com.piyushdoorwar.ahaarly.core.privacy

/**
 * ST-27 / SEC-03: **Hide app preview in recent apps**, On by default. On blanks the recents
 * thumbnail; screenshots and screen recording stay allowed (no FLAG_SECURE).
 */
internal object RecentsPreview {
    const val HIDE_BY_DEFAULT = true

    /** The value passed to `Activity.setRecentsScreenshotEnabled`. */
    fun screenshotEnabled(hidePreview: Boolean): Boolean = !hidePreview
}
