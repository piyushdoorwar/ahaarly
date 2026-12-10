package com.piyushdoorwar.ahaarly.core.barcode

import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import java.util.concurrent.CancellationException

/** PK-04/05: a decoded barcode identifies one pack, never an OCR transcription. */
internal data class PhotoProductLookup(
    val barcode: Captured<String>,
    val food: MyFood? = null,
    val savedRef: String? = null,
    val withholdPhotos: Boolean = false,
) {
    // A separate app-generated text block persists the replay decision without dropping local photos.
    val header: String get() = "$PREFIX${barcode.value}; ${if (withholdPhotos) "withheld" else "attached"}; ${savedRef.orEmpty()}"

    companion object {
        private const val PREFIX = "App photo barcode: "
        private val labelRequest = Regex(
            """\b(label|ingredients?|allergens?|fssai|nutrition(?:al)? (?:facts|table|panel|label)|expiry|expiration|best before|packaging|compare|verify|read|transcribe|what does (?:it|this) say)\b""",
            RegexOption.IGNORE_CASE,
        )

        fun withholdsPhotos(block: String): Boolean = parseHeader(block)?.get(1) == "withheld"
        fun savedRef(block: String): String? = parseHeader(block)?.get(2)?.takeIf(String::isNotBlank)
        fun barcode(block: String): String? = parseHeader(block)?.get(0)

        private fun parseHeader(block: String): List<String>? {
            if (!block.startsWith(PREFIX)) return null
            val parts = block.lineSequence().first().removePrefix(PREFIX).split("; ", limit = 3)
            return parts.takeIf { it.size == 3 && canonicalBarcode(it[0]) == it[0] && it[1] in setOf("attached", "withheld") }
        }

        /** Scan every photo before associating a code; a failed scan makes the association uncertain. */
        suspend fun <T> resolve(
            photos: List<T>, text: String,
            scan: suspend (T) -> Set<String>,
            saved: suspend (String) -> FoodReference?,
            catalog: suspend (String) -> MyFood?,
        ): PhotoProductLookup? {
            val codes = linkedSetOf<String>()
            var failed = false
            for (photo in photos) {
                try {
                    scan(photo).mapNotNullTo(codes, ::canonicalBarcode)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                }
            }
            if (failed) return null
            val code = codes.singleOrNull() ?: return null
            val barcode = Captured(code, CaptureSource.PHOTO_BARCODE)
            fun usable(food: MyFood): Boolean = food.barcode == code && food.issues().isEmpty()
            val local = saved(code)?.takeIf { usable(it.food) }
            val withhold = !labelRequest.containsMatchIn(text)
            if (local != null) return PhotoProductLookup(barcode, local.food, local.id, withhold)
            val remote = try {
                catalog(code)?.takeIf(::usable)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            return PhotoProductLookup(barcode, remote, withholdPhotos = remote != null && withhold)
        }
    }
}
