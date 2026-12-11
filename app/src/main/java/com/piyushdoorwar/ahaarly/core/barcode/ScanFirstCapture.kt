package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.MyFood

/** PK-12: the barcode is an app-owned fact, not a field Claude may supply. */
internal data class ScanFirstCapture private constructor(
    val barcode: Captured<String>?,
    val catalogMiss: Boolean,
) {
    fun context(): String = if (barcode == null) {
        "No barcode has been captured. A barcode is optional for saving to My Foods. " +
            "Do not ask for a barcode, infer one from text or a photo, or invent one."
    } else {
        "A valid barcode is already fixed by the app. Do not ask for it, reread it, or propose a replacement. " +
            if (catalogMiss) "The Ahaarly catalog confirmed that this barcode has no product row. " +
                "Read only the missing product and nutrition details from the pack. Do not estimate them."
            else "No catalog miss is established; use the supplied product facts and do not claim that the catalog has no row."
    }

    /** The tool schema has no barcode field; even a candidate that contains one cannot change it. */
    fun applyTo(candidate: MyFood): MyFood = candidate.copy(barcode = barcode?.value)

    companion object {
        fun from(raw: String?, catalogMiss: Boolean = false, source: CaptureSource = CaptureSource.SCAN): ScanFirstCapture {
            require(source.fixed)
            val fixed = raw?.let { ProductCapture.decodedBarcode(it, source) }
            return ScanFirstCapture(fixed, fixed != null && catalogMiss)
        }
    }
}
