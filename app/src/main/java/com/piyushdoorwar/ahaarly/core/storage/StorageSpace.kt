package com.piyushdoorwar.ahaarly.core.storage

import java.io.File
import java.io.IOException

/** QR-02: "Couldn't save" that names the cause; the input stays where it was typed. */
internal const val STORAGE_FULL_SAVE = "Couldn't save. Your phone is full."
internal const val STORAGE_FULL_PHOTO = "Couldn't save the photo. Your phone is almost full."

/** The check before large local work failed, so nothing was written. */
internal class NotEnoughSpace(val neededBytes: Long, cause: Throwable? = null) : IOException(
    "Not enough free space. Ahaarly needs about ${(neededBytes + 999_999) / 1_000_000} MB. Free some space, then try again.", cause)

/** A photo's own file could not be written; its half-written copy is already gone. */
internal class PhotoStorageFull(cause: Throwable) : IOException(STORAGE_FULL_PHOTO, cause)

internal object StorageSpace {
    /** Default: room to spare on top of twice the expected size. */
    const val MARGIN = 50_000_000L

    fun needed(expectedBytes: Long): Long = expectedBytes.coerceAtLeast(0) * 2 + MARGIN

    /** Before an import, a restore, an export or a snapshot. */
    fun require(folder: File, expectedBytes: Long, usable: Long = folder.usableSpace) {
        val needed = needed(expectedBytes)
        if (usable < needed) throw NotEnoughSpace(needed)
    }

    fun isFull(error: Throwable?): Boolean = generateSequence(error) { it.cause }.take(10).any {
        it is NotEnoughSpace || it is PhotoStorageFull || it.javaClass.simpleName == "SQLiteFullException" ||
            it.message?.let { text -> FULL.any(text::contains) } == true
    }

    /** The words for a failed local save: the full disk when that is why, otherwise [other]. */
    fun saveFailure(error: Throwable?, other: String): String = when {
        generateSequence(error) { it.cause }.take(10).any { it is PhotoStorageFull } -> STORAGE_FULL_PHOTO
        isFull(error) -> STORAGE_FULL_SAVE
        else -> other
    }

    // SQLite undoes the transaction itself when the disk is full, so Android's own rollback then fails and
    // can hide the first error behind the last of these.
    private val FULL = listOf("ENOSPC", "No space left on device", "database or disk is full",
        "cannot rollback - no transaction is active")
}
