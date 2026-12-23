package com.piyushdoorwar.ahaarly.ui.components

import com.piyushdoorwar.ahaarly.core.format.Spoken
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * LK-92: shown clock times follow the phone's 12 or 24-hour setting. MainActivity reads the
 * setting on create and resume; typed time fields keep their own HH:mm format.
 */
internal object AppClock {
    @Volatile var is24Hour: Boolean = true

    val format: DateTimeFormatter get() = DateTimeFormatter.ofPattern(Spoken.clockPattern(is24Hour), Locale.getDefault())
}
