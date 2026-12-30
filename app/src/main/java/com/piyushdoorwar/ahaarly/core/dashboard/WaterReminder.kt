package com.piyushdoorwar.ahaarly.core.dashboard

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable

/**
 * DH-28, DH-29, DH-33: the water reminder's device preferences. On by default, a window on the
 * phone's own clock (not the 04:00 food day) and an interval of 1, 2 or 3 hours.
 */
@Serializable
data class WaterReminderSettings(
    val on: Boolean = true,
    val start: String = "08:00",
    val end: String = "22:00",
    val intervalHours: Int = 2,
) {
    val startTime: LocalTime? get() = parse(start)
    val endTime: LocalTime? get() = parse(end)

    /** DH-29: the start before the end, at least one hour wide, and an interval of 1 to 3 hours. */
    fun valid(): Boolean {
        val from = startTime ?: return false
        val to = endTime ?: return false
        return intervalHours in INTERVALS && Duration.between(from, to) >= Duration.ofHours(1)
    }

    /** A value read from storage or a backup that breaks DH-29 falls back to the defaults, keeping the switch. */
    fun orDefaults(): WaterReminderSettings = if (valid()) this else WaterReminderSettings(on = on)

    companion object {
        val INTERVALS = listOf(1, 2, 3)
        private val HH_MM = DateTimeFormatter.ofPattern("HH:mm")
        fun format(time: LocalTime): String = time.format(HH_MM)
        private fun parse(text: String): LocalTime? = runCatching { LocalTime.parse(text, HH_MM) }.getOrNull()
    }
}

/** What one check knows. Drinks are those counted by DH-11; alcohol is never among them. */
data class WaterReminderInput(
    val now: ZonedDateTime,
    val settings: WaterReminderSettings,
    val permissionGranted: Boolean,
    val setupFinished: Boolean,
    val lastDrinkAt: Instant?,
    val lastPostedAt: Instant?,
    /** Reminders posted on [postedDay]; another day counts as none. */
    val postedDay: LocalDate?,
    val postedCount: Int,
    val fluidsTodayMl: Double,
    val fluidsTargetMl: Int?,
)

/** DH-30, DH-32: one pure decision per WorkManager check, tested over a fake clock. */
object WaterReminderPolicy {
    const val MAX_PER_DAY = 6

    fun postedToday(input: WaterReminderInput): Int =
        if (input.postedDay == input.now.toLocalDate()) input.postedCount else 0

    /**
     * True when a reminder should be posted now. At most one is posted per check, and a post
     * starts a new interval, so a check that runs long after it was due posts once, never several.
     */
    fun due(input: WaterReminderInput): Boolean {
        val settings = input.settings
        if (!settings.on || !input.permissionGranted || !input.setupFinished || !settings.valid()) return false
        val time = input.now.toLocalTime()
        if (time < settings.startTime!! || time >= settings.endTime!!) return false
        val interval = Duration.ofHours(settings.intervalHours.toLong())
        val now = input.now.toInstant()
        // The first reminder of a day is due at the window start or one interval after the last drink.
        if (input.lastDrinkAt != null && input.lastDrinkAt > now - interval) return false
        if (input.lastPostedAt != null && input.lastPostedAt > now - interval) return false
        if (postedToday(input) >= MAX_PER_DAY) return false
        val target = input.fluidsTargetMl
        if (target != null && target > 0 && input.fluidsTodayMl >= target) return false
        return true
    }

    /** DH-31: no amount, total, name or food. */
    const val TITLE = "Time for some water"
    const val BODY = "Log a drink when you have had one."
    const val CHANNEL_NAME = "Water reminders"
}

/** DX-41: what the new reminder channel takes over from the one without the chime. */
data class ReminderChannelSetup(val importance: Int, val chime: Boolean)

object ReminderChannelPolicy {
    /** NotificationManager.IMPORTANCE_DEFAULT; `core` has no Android imports. */
    const val DEFAULT_IMPORTANCE = 3

    /**
     * Android keeps a channel's sound, so the chime needs a new channel. A lowered or raised
     * importance is kept, and a channel the user silenced stays silent.
     */
    fun carryOver(oldImportance: Int?, oldHadSound: Boolean): ReminderChannelSetup =
        if (oldImportance == null) ReminderChannelSetup(DEFAULT_IMPORTANCE, chime = true)
        else ReminderChannelSetup(oldImportance, chime = oldHadSound)
}
