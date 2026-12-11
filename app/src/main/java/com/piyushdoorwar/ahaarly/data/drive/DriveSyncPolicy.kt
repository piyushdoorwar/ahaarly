package com.piyushdoorwar.ahaarly.data.drive

import java.time.Duration
import java.time.Instant

// Do not migrate a user's only recent backup to a format this build cannot restore.
// Enable together with DS-14/15/18 and DS-23 (restore, delete and privacy).
internal const val INCREMENTAL_BACKUP_ENABLED = false
internal const val SYNC_DEBOUNCE_SECONDS = 30L
internal const val SYNC_MAX_RETRIES = 3

internal fun driveAutomaticBlocked(error: String?): Boolean =
    error in setOf(DriveFailure.ACCESS.message, DriveFailure.FULL.message, REVOKE_FAILED,
        "This backup needs a newer version of Ahaarly.")

internal fun incrementalDelaySeconds(foreground: Boolean, openedOrConnected: Boolean): Long =
    if (foreground && !openedOrConnected) SYNC_DEBOUNCE_SECONDS else 0L

internal fun initialSyncNeedsUnmetered(initialComplete: Boolean, automatic: Boolean): Boolean =
    automatic && !initialComplete

internal fun incrementalOverdueSince(oldestPending: Long?, now: Instant): Instant? =
    oldestPending?.let(Instant::ofEpochMilli)?.takeIf { Duration.between(it, now) >= Duration.ofDays(3) }
