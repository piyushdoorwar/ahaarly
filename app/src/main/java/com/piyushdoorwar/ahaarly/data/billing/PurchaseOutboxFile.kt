package com.piyushdoorwar.ahaarly.data.billing

import android.content.Context
import android.util.AtomicFile
import com.piyushdoorwar.ahaarly.core.billing.OutboxEntry
import com.piyushdoorwar.ahaarly.core.billing.PurchaseOutboxCodec
import com.piyushdoorwar.ahaarly.core.billing.PurchaseOutboxStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * BL-16, BL-24, HA-73: the purchase outbox in the app's no-backup directory, so it is never in an
 * Android backup, a local backup export or Drive sync. It holds only the token, product id, first
 * seen and last sent times and the last outcome, and is written whole and atomically.
 */
internal class PurchaseOutboxFile(context: Context) : PurchaseOutboxStore {
    private val file = AtomicFile(File(context.applicationContext.noBackupFilesDir, "play-purchase-outbox"))

    override suspend fun read(): List<OutboxEntry> = withContext(Dispatchers.IO) {
        PurchaseOutboxCodec.decode(runCatching { file.readFully().decodeToString() }.getOrNull())
    }

    override suspend fun write(entries: List<OutboxEntry>) {
        withContext(Dispatchers.IO) {
            if (entries.isEmpty()) {
                file.delete()
                return@withContext
            }
            val stream = file.startWrite()
            try {
                stream.write(PurchaseOutboxCodec.encode(entries).encodeToByteArray())
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
        }
    }
}
