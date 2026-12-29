package com.piyushdoorwar.ahaarly.core.chat

import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.roundToInt

object PhotoPolicy {
    const val MAX_ATTACHMENTS = 4
    const val KEEP_FOREVER = 0
    const val DEFAULT_RETENTION_DAYS = 30
    val retentionOptions = listOf(7, DEFAULT_RETENTION_DAYS, 90, KEEP_FOREVER)

    /** DC-11: preserve aspect ratio and never upscale. */
    fun dimensions(width: Int, height: Int): Pair<Int, Int> {
        require(width > 0 && height > 0)
        val scale = (1568.0 / maxOf(width, height)).coerceAtMost(1.0)
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    /** QR-12: the size to decode a photo at so that it just covers a [side] square; never larger than the photo. */
    fun coverSize(width: Int, height: Int, side: Int): Pair<Int, Int> {
        require(width > 0 && height > 0 && side > 0)
        val scale = (side.toDouble() / minOf(width, height)).coerceAtMost(1.0)
        return ceil(width * scale).toInt() to ceil(height * scale).toInt()
    }

    /** DC-14: keep photos through the last day of their retention period. */
    fun expired(day: LocalDate, today: LocalDate, retentionDays: Int): Boolean =
        retentionDays > KEEP_FOREVER && day.isBefore(today.minusDays(retentionDays.toLong()))
}
