package com.piyushdoorwar.ahaarly.data.drive

import java.time.Duration
import java.time.Instant

// Restore, delete and privacy disclosures are implemented. DS-24 physical-device
// acceptance is a release prerequisite, not an excuse to publish an untested APK.
internal const val INCREMENTAL_BACKUP_ENABLED = true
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

/** A Drive preview is bound to the account that supplied its bytes. Local imports are not. */
internal fun restoreOwnerMatches(previewOwner: String?, activeOwner: String?): Boolean =
    previewOwner == null || previewOwner == activeOwner
