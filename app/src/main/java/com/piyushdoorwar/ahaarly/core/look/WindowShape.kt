package com.piyushdoorwar.ahaarly.core.look

/** NV-17: how the app's own window is laid out. It is the window's size, never the device's. */
data class WindowShape(val rail: Boolean = false, val short: Boolean = false) {
    companion object {
        /** From this width the bottom bar becomes a navigation rail at the start edge. */
        const val RAIL_WIDTH = 600f
        /** Under this height the keyboard hides the totals strip and the tab bar. */
        const val SHORT_HEIGHT = 480f
        /** DESIGN.md: the widest a dialog grows; sheets keep Material's own 640dp. */
        const val DIALOG_WIDTH = 560

        /** The room a page needs to keep its fixed part above a list and a footer (Meal plan). */
        const val FIXED_PART_ROOM = 600f

        /** A height that is not known yet (0) keeps the fixed part where it is. */
        fun fixedPartScrolls(pageHeightDp: Float, fontScale: Float): Boolean =
            pageHeightDp > 0f && pageHeightDp < FIXED_PART_ROOM * fontScale.coerceAtLeast(1f)

        /** A size that is not known yet (0) reads as an ordinary phone. */
        fun of(widthDp: Float, heightDp: Float) = WindowShape(
            rail = widthDp >= RAIL_WIDTH,
            short = heightDp > 0f && heightDp < SHORT_HEIGHT,
        )
    }
}

/**
 * NV-17: the camera view's largest height in dp. In a short window it stands beside its controls;
 * otherwise it is above them. Either way the shutter is in view without scrolling.
 */
internal fun viewfinderMaxHeight(windowHeightDp: Float, sheetLimitDp: Float, short: Boolean): Float =
    if (short) (windowHeightDp - 136f).coerceAtLeast(96f) else (sheetLimitDp - 160f).coerceAtLeast(160f)
