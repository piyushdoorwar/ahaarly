package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.text.TextLimit

/**
 * SEC-18: the ways into today's chat from outside the app. Each opens a screen and does nothing else;
 * an action that isn't here is ignored.
 */
enum class WayIn(val action: String, val label: String? = null) {
    /** DH-45: the water reminder's tap, and NV-18's Add water. */
    ADD_WATER("com.piyushdoorwar.ahaarly.ADD_WATER", "Add water"),
    LOG_FOOD("com.piyushdoorwar.ahaarly.LOG_FOOD", "Log food"),
    TAKE_PHOTO("com.piyushdoorwar.ahaarly.TAKE_PHOTO", "Take photo"),
    SCAN_BARCODE("com.piyushdoorwar.ahaarly.SCAN_BARCODE", "Scan barcode");

    companion object {
        /** NV-18: long-pressing the app icon, in this order. */
        val shortcuts = listOf(LOG_FOOD, TAKE_PHOTO, SCAN_BARCODE, ADD_WATER)
        fun of(action: String?): WayIn? = entries.firstOrNull { it.action == action }
    }
}

/** DC-19: a photo or text shared into the app joins today's draft; nothing is sent. */
object SharedIn {
    const val TOO_MANY = "Only ${PhotoPolicy.MAX_ATTACHMENTS} photos fit in one message."
    const val UNREADABLE = "Couldn't open that photo. Try Choose photos."
    /** SEC-17: checked before the image is decoded. */
    const val MAX_BYTES = 50_000_000L
    const val MAX_PIXELS = 100_000_000L

    /** What the composer holds after [shared] joins [draft]: on a new line, cut to the composer's limit. */
    fun text(draft: String, shared: String?): String {
        val clean = TextLimit.change("", shared.orEmpty().take(TextLimit.CHAT * 2), TextLimit.CHAT, lines = true).text.trim()
        return if (clean.isEmpty()) draft else TextLimit.cut(if (draft.isBlank()) clean else draft.trimEnd() + "\n" + clean, TextLimit.CHAT)
    }

    fun fits(bytes: Long, width: Int, height: Int): Boolean = bytes <= MAX_BYTES && width.toLong() * height <= MAX_PIXELS
}
