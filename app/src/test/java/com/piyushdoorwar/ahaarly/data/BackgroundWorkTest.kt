package com.piyushdoorwar.ahaarly.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** QR-06: background work is small and listed. A new job fails here until spec 47 names it. */
class BackgroundWorkTest {
    private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
    private val sources = main.walkTopDown().filter { it.extension == "kt" }.map { it.readText() }.toList()

    private fun found(pattern: String) = sources.flatMap { Regex(pattern).findAll(it).map { m -> m.groupValues.drop(1).joinToString(" ") } }.toSet()

    @Test fun `QR-06 the background jobs are exactly the listed ones`() {
        val listed = setOf("WaterReminderWorker", "DriveBackupWorker", "DriveSyncTriggerWorker", "CatalogDraftWorker", "MyFoodCatalogWorker")
        assertEquals(listed, found("""class (\w+)\([^)]*WorkerParameters\)"""))
        assertEquals(listed, found("""(?:OneTime|Periodic)WorkRequestBuilder<(\w+)>"""))
    }

    @Test fun `QR-06 only the reminder check and the daily backup repeat, no more often than their specs say`() {
        assertEquals(setOf("WaterReminderWorker 15 MINUTES", "DriveBackupWorker 1 DAYS"),
            found("""PeriodicWorkRequestBuilder<(\w+)>\((\d+), TimeUnit\.(\w+)\)"""))
    }

    @Test fun `QR-06 nothing holds the phone awake, needs an exact alarm or runs as a foreground service`() {
        val manifest = File(main, "AndroidManifest.xml").readText()
        for (name in listOf("WAKE_LOCK", "SCHEDULE_EXACT_ALARM", "USE_EXACT_ALARM", "FOREGROUND_SERVICE", "<service"))
            assertEquals(name, false, manifest.lines().any { name in it && "tools:node=\"remove\"" !in it })
        assertEquals(emptySet<String>(), found("""\b(AlarmManager|WakeLock|startForeground\w*|setForeground\w*|setExpedited|JobScheduler)\b"""))
    }
}
