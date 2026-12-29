package com.piyushdoorwar.ahaarly.data.backup

import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant

/**
 * BK-31: the one safety copy a restore leaves behind, for 7 days. It lives in private storage outside every
 * backup. A copy is written under a second name first, so a restore that never happened keeps the older one.
 */
internal class RestoreUndoFile(private val directory: File, private val now: () -> Instant = Instant::now) {
    private val waiting = File(directory, "next.json")

    private fun kept(): File? = directory.listFiles().orEmpty().firstOrNull { madeAt(it) != null }
    private fun madeAt(file: File): Instant? = file.name.removeSurrounding("before-", ".json").toLongOrNull()?.let(Instant::ofEpochMilli)

    /** The copy and when its restore ran, or null once 7 days are over. */
    fun current(): Pair<File, Instant>? {
        val file = kept() ?: return null
        val made = requireNotNull(madeAt(file))
        val age = Duration.between(made, now())
        // A clock moved back must not keep it for longer.
        if (age.isNegative || age >= KEEP) { file.delete(); return null }
        return file to made
    }

    fun next(): File {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("No place for the safety copy")
        return waiting
    }

    /** The restore is done: its own copy replaces the older one, or none is left when it wrote none. */
    fun commit() {
        kept()?.delete()
        if (waiting.isFile) waiting.renameTo(File(directory, "before-${now().toEpochMilli()}.json"))
    }

    /** Nothing was restored, so the older copy still stands. */
    fun abandon() { waiting.delete() }

    fun clear() { directory.listFiles().orEmpty().forEach { it.delete() } }

    companion object { val KEEP: Duration = Duration.ofDays(7) }
}
