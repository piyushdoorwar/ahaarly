package com.piyushdoorwar.ahaarly.data

import java.io.File

/** QR-14: what an ended app left in its cache. Nothing here is the only copy of anything. */
internal object TempFiles {
    private val LEFT_BEHIND = listOf("import-", "sync-restore-", "drive-export-", "drive-import-",
        "drive-sync-", "sync-read-", "sync-head-")

    /** Removes import staging and exports from before [startedAt]; a job that began with this start keeps its own. */
    fun clean(cache: File, startedAt: Long) {
        cache.listFiles().orEmpty()
            .filter { file -> LEFT_BEHIND.any(file.name::startsWith) && file.lastModified() < startedAt }
            .forEach { it.deleteRecursively() }
    }
}
