package com.piyushdoorwar.ahaarly.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException
import java.io.OutputStream

/**
 * QR-02: writes a file the system picker returned. After a failure a half-written or empty file goes, but a
 * file that was picked to be replaced and has not been opened yet stays as it was.
 */
internal suspend fun writePickedDocument(
    context: Context, uri: Uri,
    delete: (Uri) -> Unit = { DocumentsContract.deleteDocument(context.contentResolver, it) },
    write: suspend (open: () -> OutputStream) -> Unit,
) {
    var opened = false
    try {
        write {
            opened = true
            context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
        }
    } catch (e: Exception) {
        val empty = !opened && runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length == 0L }
        }.getOrNull() == true
        if (opened || empty) runCatching { delete(uri) }
        throw e
    }
}
