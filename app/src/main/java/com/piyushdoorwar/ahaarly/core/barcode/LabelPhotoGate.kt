package com.piyushdoorwar.ahaarly.core.barcode

/** LR-06..08: staged evidence stays local until one explicitly requested fallback. */
internal data class LabelPhotoGate(val withheld: Boolean, val requested: Boolean = false) {
    fun <T> apiPhotos(photos: List<T>): List<T> = if (withheld) emptyList() else photos
    fun canRequest(reason: String?, available: Boolean): Boolean =
        withheld && !requested && available && !reason.isNullOrBlank() && reason.length <= 500
}
