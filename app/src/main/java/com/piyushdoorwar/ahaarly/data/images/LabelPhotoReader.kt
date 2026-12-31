package com.piyushdoorwar.ahaarly.data.images

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.piyushdoorwar.ahaarly.core.barcode.LabelReading
import com.piyushdoorwar.ahaarly.core.barcode.LabelRules
import com.piyushdoorwar.ahaarly.data.catalog.labelPhotoBarcodes
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

internal data class PhotoLabelRead(
    val barcodes: Set<String>, val text: String, val reading: LabelReading,
    val otherConflictingPanels: Boolean = false,
    /** MR-12: false when a recognizer failed, so an empty [text] does not mean a photo without text. */
    val textReadable: Boolean = true,
) {
    val hasConflictingPanels: Boolean get() = otherConflictingPanels || LabelRules.hasConflictingPanels(text)
}

/** LR-01: bundled on-device recognizers, no network and no image logging. */
internal suspend fun readLabelPhoto(context: Context, file: File): PhotoLabelRead {
    val barcodes = labelPhotoBarcodes(context, file)
    val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, Uri.fromFile(file)) }
    var failed = false
    suspend fun safely(read: suspend () -> String): String = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        failed = true
        ""
    }
    val latin = safely { recognize(TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS), image) }
    val devanagari = safely { recognize(TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build()), image) }
    val candidates = listOf(latin, devanagari).filter(String::isNotBlank).distinct().map { it to LabelRules.read(it) }
    val accepted = candidates.filter { it.second.accepted }
    // Never combine different OCR readings into one nutrition table.
    val selected = accepted.firstOrNull() ?: candidates.filter { it.second.isLabel }.maxByOrNull { it.first.length }
        ?: candidates.maxByOrNull { it.first.length }
    val text = selected?.first.orEmpty()
    val result = when {
        accepted.map { it.second.capture }.distinct().size > 1 -> LabelReading(true, null, "OCR readings disagree")
        else -> selected?.second ?: LabelReading(false, null, "No readable text")
    }
    return PhotoLabelRead(barcodes, text, result,
        otherConflictingPanels = candidates.any { (candidateText, _) -> LabelRules.hasConflictingPanels(candidateText) },
        textReadable = !failed)
}

private suspend fun recognize(recognizer: TextRecognizer, image: InputImage): String =
    suspendCancellableCoroutine { continuation ->
        try {
            recognizer.process(image).addOnCompleteListener { task ->
                recognizer.close()
                if (!continuation.isActive) return@addOnCompleteListener
                if (task.isSuccessful) continuation.resume(task.result.text)
                else continuation.resumeWithException(task.exception ?: IOException("Couldn't read the label."))
            }
        } catch (e: RuntimeException) {
            recognizer.close()
            continuation.resumeWithException(e)
        }
    }
