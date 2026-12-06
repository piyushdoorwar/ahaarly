package com.piyushdoorwar.ahaarly.core.update

import java.time.Duration
import java.time.Instant

/** UP-01, UP-02, UP-03: when to check, and whether to offer a release. */
object UpdatePolicy {
    val CHECK_INTERVAL: Duration = Duration.ofHours(24)

    fun isCheckDue(lastCheck: Instant?, now: Instant): Boolean =
        lastCheck == null || lastCheck.isAfter(now) || Duration.between(lastCheck, now) >= CHECK_INTERVAL

    /**
     * Offer [latest] when it is newer than the installed version (a dev build, which does not
     * parse, never prompts) and I have not tapped Later on that same version.
     */
    fun shouldOffer(installed: String?, latest: AppVersion, dismissed: String?): Boolean {
        val current = AppVersion.parse(installed) ?: return false
        if (latest <= current) return false
        return AppVersion.parse(dismissed) != latest
    }
}
