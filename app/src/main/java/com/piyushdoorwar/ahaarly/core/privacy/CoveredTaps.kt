package com.piyushdoorwar.ahaarly.core.privacy

/** SEC-16: what happens to one touch event on a screen that can't be undone. */
internal enum class TouchVerdict { PASS, DROP, CANCEL }

/**
 * SEC-16: a tap that came through another app's window is dropped from its first event to its last. When the
 * cover appears during a tap, the screen is told that the tap was cancelled, so nothing is pressed.
 */
internal class CoveredTaps {
    private var dropping = false

    fun verdict(starts: Boolean, covered: Boolean): TouchVerdict = when {
        starts -> { dropping = covered; if (covered) TouchVerdict.DROP else TouchVerdict.PASS }
        dropping -> TouchVerdict.DROP
        covered -> { dropping = true; TouchVerdict.CANCEL }
        else -> TouchVerdict.PASS
    }

    companion object {
        const val MESSAGE = "Another app is covering this screen. Close it and try again."
    }
}
