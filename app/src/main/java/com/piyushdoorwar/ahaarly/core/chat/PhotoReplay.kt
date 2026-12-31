package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.serialization.json.JsonObject

/** CL-09c: a photo is read by Claude once, on the turn that carries it; later requests carry text. */
object PhotoReplay {
    const val EARLIER_PHOTO = "[photo read on this turn; what it showed is in the reply that follows]"

    /** Sent once, with the request that carries new photos; never stored with the turn. */
    const val READ_ONCE_NOTE = "App note: these photos are sent only with this message. Later messages get only text, " +
        "never the photos again. In this reply (the proposal's items, note and label, or its text when there is no proposal), state what later " +
        "messages will need from the photos: the foods and portions seen, and any brand, pack size, barcode or label " +
        "values read."

    /** Image blocks for a replayed user turn: the turn's own photos only while it is the latest turn. */
    fun images(latest: Boolean, present: List<Boolean>, image: (Int) -> JsonObject): List<JsonObject> =
        present.mapIndexed { index, exists ->
            when {
                !exists -> RequestPlan.text("[photo removed]")
                latest -> image(index)
                else -> RequestPlan.text(EARLIER_PHOTO)
            }
        }

    /** The one-request note follows the latest turn's images, when it sends any. */
    fun note(latest: Boolean, present: List<Boolean>): List<JsonObject> =
        if (latest && present.any { it }) listOf(RequestPlan.text(READ_ONCE_NOTE)) else emptyList()
}
