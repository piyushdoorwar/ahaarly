package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.data.db.PendingSyncChanges
import com.piyushdoorwar.ahaarly.data.drive.DriveStatus
import java.time.Duration
import java.time.Instant

/** DS-10/19: prioritize recoverable failures over progress and normal success states. */
internal fun backupStatusText(status: DriveStatus, pending: PendingSyncChanges?, uploading: Boolean, now: Instant): String {
    status.error?.let { return it }
    if (uploading) return "Backing up…"
    if (!status.initialSnapshotComplete) return "First backup waiting for Wi-Fi or unmetered data"
    if (pending == null) return "Checking backup status…"
    if (pending.count == 1) return "1 change waiting to back up"
    if (pending.count > 1) return "${pending.count} changes waiting to back up"
    val last = status.lastTime?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return "Not backed up yet"
    val minutes = Duration.between(last, now).toMinutes().coerceAtLeast(0)
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> "Backed up just now"
        minutes == 1L -> "Backed up 1 minute ago"
        minutes < 60 -> "Backed up $minutes minutes ago"
        hours == 1L -> "Backed up 1 hour ago"
        hours < 24 -> "Backed up $hours hours ago"
        days == 1L -> "Backed up 1 day ago"
        else -> "Backed up $days days ago"
    }
}

/** BK-24a: a clean, verified backup is distinct from pending, unknown or failed work. */
internal fun backupDriveSummary(status: DriveStatus, pending: PendingSyncChanges?, now: Instant): String {
    val detail = backupStatusText(status, pending, false, now)
    return if (status.error == null && status.initialSnapshotComplete && pending?.count == 0 &&
        status.lastTime?.let { runCatching { Instant.parse(it) }.getOrNull() } != null)
        "Backup is up to date · $detail" else detail
}

/**
 * BK-14: a failure from tapping Back up now stays on screen only until a later backup
 * succeeds, manual or automatic. An older failure never outranks a newer success.
 */
internal fun manualFailureStillCurrent(failedAt: Instant?, lastSuccess: String?): Boolean {
    if (failedAt == null) return true
    val success = lastSuccess?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return true
    return !success.isAfter(failedAt)
}
