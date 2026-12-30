package com.piyushdoorwar.ahaarly.data.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.MainActivity
import com.piyushdoorwar.ahaarly.R
import com.piyushdoorwar.ahaarly.core.dashboard.ReminderChannelPolicy
import com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderInput
import com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderPolicy
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/**
 * Spec 17 DH-28..DH-33: a local water reminder. The app schedules and posts it itself from a
 * WorkManager check; no server, no push and no exact alarms (DH-32). Nothing leaves the phone.
 */
internal object WaterReminders {
    const val CHANNEL_ID = "water_reminders_chime"
    /** The channel before DX-41, which played the phone's default sound. */
    private const val OLD_CHANNEL_ID = "water_reminders"
    const val NOTIFICATION_ID = 4_017
    /** DH-31: the tap opens Add drink with Water preselected; it never logs anything itself. */
    const val ACTION_ADD_DRINK = "com.piyushdoorwar.ahaarly.action.ADD_DRINK"
    private const val WORK = "water-reminder-check"

    fun permissionGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** DH-31, DX-41: one channel with Ahaarly's chime, taking over a choice made on the old one. */
    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val old = manager.getNotificationChannel(OLD_CHANNEL_ID)
            val setup = ReminderChannelPolicy.carryOver(old?.importance, old?.sound != null)
            val channel = NotificationChannel(CHANNEL_ID, WaterReminderPolicy.CHANNEL_NAME, setup.importance)
            // By name, not by id: resource ids can change between builds and the channel keeps the URI.
            val chime = "android.resource://${context.packageName}/raw/water_chime".toUri()
            channel.setSound(chime.takeIf { setup.chime }, AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
            manager.createNotificationChannel(channel)
        }
        manager.deleteNotificationChannel(OLD_CHANNEL_ID)
    }

    /** DH-32: a periodic check (WorkManager's 15-minute minimum); it survives a phone restart. */
    fun schedule(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WaterReminderWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    /** DH-31: cleared when a drink is saved. */
    fun clear(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

    // The permission is checked on the line below; a revoke in between is caught at notify.
    @SuppressLint("MissingPermission")
    internal fun post(context: Context) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ||
            !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        ensureChannel(context)
        val open = PendingIntent.getActivity(context, NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).setAction(ACTION_ADD_DRINK)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_drink)
            .setContentTitle(WaterReminderPolicy.TITLE)
            .setContentText(WaterReminderPolicy.BODY)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
        catch (_: SecurityException) { /* The permission was revoked between the check and the post. */ }
    }
}

class WaterReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as AhaarlyApp).container
        if (!container.databaseGate.open()) return Result.success() // QR-03: no reminder without the drinks.
        val settings = container.settings.values.first()
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        val dao = container.database.drinkDao()
        val foodDay = DayBoundary.dayOf(now.toInstant(), zone)
        val input = WaterReminderInput(
            now = now,
            settings = settings.waterReminder,
            permissionGranted = WaterReminders.permissionGranted(applicationContext),
            setupFinished = settings.onboarding?.finished == true,
            lastDrinkAt = dao.latestLoggedConsumedAt()?.let(Instant::ofEpochMilli),
            lastPostedAt = settings.waterReminderPostedAt?.let(Instant::ofEpochMilli),
            postedDay = settings.waterReminderPostedDay?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            postedCount = settings.waterReminderPostedCount,
            fluidsTodayMl = dao.loggedOn(foodDay.toString()).sumOf { it.volumeMl },
            fluidsTargetMl = settings.dashboard.targetsOn(foodDay).fluids,
        )
        if (WaterReminderPolicy.due(input)) {
            container.settings.recordWaterReminderPosted(now.toInstant(), now.toLocalDate())
            WaterReminders.post(applicationContext)
        }
        return Result.success()
    }
}
