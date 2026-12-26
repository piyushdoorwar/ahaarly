package com.piyushdoorwar.ahaarly.data.db

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * QR-03: the files around a database that cannot be opened. The damaged file is only ever moved, and only
 * once a restore is complete in a file of its own, so stopping at any point loses nothing.
 */
internal class DatabaseFiles(val live: File, private val folder: File) {
    /** A restore is built here, beside the damaged file, never over it. */
    val restored = File(live.parentFile, "ahaarly-restore.db")
    private val damagedMarker = File(folder, "damaged")
    private val restoredMarker = File(folder, "restored")

    val markedDamaged get() = damagedMarker.exists()

    fun markDamaged() {
        folder.mkdirs()
        damagedMarker.createNewFile()
    }

    fun clearDamaged() { Files.deleteIfExists(damagedMarker.toPath()) }

    /** At start: finish a swap that was cut short, or drop a restore that never completed. True when it swapped. */
    fun resume(): Boolean {
        if (restoredMarker.exists()) {
            finishSwap()
            return true
        }
        deleteRestored()
        return false
    }

    fun deleteRestored() = parts(restored).forEach { Files.deleteIfExists(it.toPath()) }

    /** The restored database is complete and closed. From the marker on, [resume] can finish the job. */
    fun swap(now: Instant) {
        if (!restored.isFile) throw IOException("No restored database")
        if (File(restored.path + "-wal").length() > 0) throw IOException("The restored database is still open")
        folder.mkdirs()
        val draft = File(folder, "restored.tmp")
        draft.writeText("$KEPT_PREFIX${now.toEpochMilli()}")
        Files.move(draft.toPath(), restoredMarker.toPath(), StandardCopyOption.ATOMIC_MOVE)
        finishSwap()
    }

    private fun finishSwap() {
        // While the restored file is still here, the live one is the damaged one.
        if (restored.isFile) {
            val kept = File(folder, restoredMarker.readText().trim())
            check(kept.name.startsWith(KEPT_PREFIX) && kept.parentFile == folder)
            Files.createDirectories(kept.toPath())
            parts(live).filter(File::exists).forEach {
                Files.move(it.toPath(), File(kept, it.name).toPath(), StandardCopyOption.ATOMIC_MOVE)
            }
            Files.move(restored.toPath(), live.toPath(), StandardCopyOption.ATOMIC_MOVE)
        }
        deleteRestored()
        clearDamaged()
        Files.deleteIfExists(restoredMarker.toPath())
    }

    /** A damaged file that was moved aside by a restore goes after [KEEP]. */
    fun removeExpired(now: Instant) {
        folder.listFiles().orEmpty().filter { it.isDirectory && it.name.startsWith(KEPT_PREFIX) }.forEach { kept ->
            val movedAt = kept.name.removePrefix(KEPT_PREFIX).toLongOrNull()?.let(Instant::ofEpochMilli) ?: return@forEach
            if (Duration.between(movedAt, now) >= KEEP) kept.deleteRecursively()
        }
    }

    /** One file for support: the damaged database with its write-ahead log, which may hold the newest rows. */
    fun copyTo(output: OutputStream) {
        if (!live.isFile) throw IOException("No database file")
        ZipOutputStream(output).use { zip ->
            parts(live).filter { it.isFile && !it.name.endsWith("-shm") }.forEach { file ->
                zip.putNextEntry(ZipEntry(file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun size(): Long = parts(live).sumOf(File::length)

    private fun parts(file: File) = listOf("", "-wal", "-shm", "-journal").map { File(file.path + it) }

    companion object {
        val KEEP: Duration = Duration.ofDays(30)
        private const val KEPT_PREFIX = "kept-"
    }
}
