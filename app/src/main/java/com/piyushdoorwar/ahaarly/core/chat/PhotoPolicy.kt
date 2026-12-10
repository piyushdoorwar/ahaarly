package com.piyushdoorwar.ahaarly.core.chat

import java.time.LocalDate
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

    /** DC-14: keep photos through the last day of their retention period. */
    fun expired(day: LocalDate, today: LocalDate, retentionDays: Int): Boolean =
        retentionDays > KEEP_FOREVER && day.isBefore(today.minusDays(retentionDays.toLong()))
}
