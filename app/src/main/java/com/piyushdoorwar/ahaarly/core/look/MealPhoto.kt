package com.piyushdoorwar.ahaarly.core.look

/**
 * LK-60: the user's own meal photo for a logged entry. An entry shows the first photo of the
 * user message that started the turn its proposal came from, only while that photo is still
 * kept on the phone (DC-14, ST-10). Otherwise the row falls back to the lettered tile.
 */
object MealPhoto {
    data class Turn(val role: String, val photos: List<String>)

    /** The first photo of the nearest user message before [index], or null if it had none. */
    fun sourcePhoto(turns: List<Turn>, index: Int, kept: (String) -> Boolean): String? {
        for (i in (index - 1) downTo 0) {
            val turn = turns.getOrNull(i) ?: return null
            if (turn.role == "user") return turn.photos.firstOrNull()?.takeIf(kept)
        }
        return null
    }

    /** The first photo of a stored user message, while it is kept. */
    fun keptPhoto(photos: List<String>, kept: (String) -> Boolean): String? = photos.firstOrNull()?.takeIf(kept)
}
