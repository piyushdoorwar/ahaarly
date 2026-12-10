package com.piyushdoorwar.ahaarly.data.catalog

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

internal suspend fun labelPhotoBarcodes(context: Context, file: File): Set<String> {
    val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, Uri.fromFile(file)) }
    val scanner = BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(
        Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_EAN_13, Barcode.FORMAT_ITF,
    ).build())
    return suspendCancellableCoroutine { continuation ->
        try {
            scanner.process(image).addOnCompleteListener { task ->
                scanner.close()
                if (!continuation.isActive) return@addOnCompleteListener
                if (task.isSuccessful) continuation.resume(task.result.mapNotNull(::catalogCode).toSet())
                else continuation.resumeWithException(task.exception ?: IOException("Couldn't check the label barcode."))
            }
        } catch (error: RuntimeException) {
            scanner.close()
            continuation.resumeWithException(error)
        }
    }
}

internal fun catalogCode(barcode: Barcode): String? {
    val raw = barcode.rawValue.orEmpty()
    if (barcode.format == Barcode.FORMAT_ITF && raw.length != 14) return null
    return canonicalBarcode(raw)
}
