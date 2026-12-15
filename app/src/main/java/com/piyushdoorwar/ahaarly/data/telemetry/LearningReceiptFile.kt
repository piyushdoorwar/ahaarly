package com.piyushdoorwar.ahaarly.data.telemetry

import android.util.AtomicFile
import com.piyushdoorwar.ahaarly.core.telemetry.LearningReceiptPersistence
import com.piyushdoorwar.ahaarly.core.telemetry.LearningReceiptSnapshot
import java.io.File
import kotlinx.serialization.json.Json

/** RSI-03: atomic, app-private, no-backup checkpoint. Never part of the upload queue. */
internal class LearningReceiptFile(file: File) : LearningReceiptPersistence {
    private val atomic = AtomicFile(file)
    private val json = Json { ignoreUnknownKeys = false }
    private val limit = 256 * 1024

    override fun load(): LearningReceiptSnapshot? = try {
        if (atomic.baseFile.length() > limit) null
        else atomic.openRead().use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > limit) return@use null
                output.write(buffer, 0, count)
            }
            json.decodeFromString(LearningReceiptSnapshot.serializer(), output.toByteArray().decodeToString())
        }
    } catch (_: Exception) { null }

    override fun save(snapshot: LearningReceiptSnapshot): Boolean {
        val bytes = try { json.encodeToString(LearningReceiptSnapshot.serializer(), snapshot).encodeToByteArray() }
            catch (_: Exception) { return false }
        if (bytes.size > limit) return false
        val stream = try { atomic.startWrite() } catch (_: Exception) { return false }
        return try {
            stream.write(bytes)
            atomic.finishWrite(stream)
            load() == snapshot
        } catch (_: Exception) {
            atomic.failWrite(stream)
            false
        }
    }

    override fun clear(): Boolean = try {
        atomic.delete()
        val file = atomic.baseFile
        !file.exists() && !File(file.path + ".bak").exists() && !File(file.path + ".new").exists()
    } catch (_: Exception) { false }
}
