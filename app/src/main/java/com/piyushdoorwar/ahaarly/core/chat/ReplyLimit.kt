package com.piyushdoorwar.ahaarly.core.chat

/**
 * CL-04a: how long a reply may be, and the one second try of a photo message whose reply ran into that
 * limit. One instance for each user message.
 */
class ReplyLimit {
    private var tried = false

    /**
     * True once, for a cut-off reply to a request [withPhotos]: drop the reply and send the same request
     * again. It is neither a correction (SK-04) nor an escalation (MR-05).
     */
    fun tryAgain(withPhotos: Boolean, stopReason: String?): Boolean {
        if (tried || !withPhotos || stopReason != "max_tokens") return false
        tried = true
        return true
    }

    companion object {
        const val TEXT = 16_000L
        const val PHOTOS = 8_000L

        /** [withPhotos]: the new turn of this request carries photos. */
        fun tokens(withPhotos: Boolean): Long = if (withPhotos) PHOTOS else TEXT
    }
}
