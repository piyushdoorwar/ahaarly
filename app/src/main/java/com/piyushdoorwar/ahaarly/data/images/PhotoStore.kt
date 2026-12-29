package com.piyushdoorwar.ahaarly.data.images

import com.piyushdoorwar.ahaarly.core.storage.PhotoStorageFull
import com.piyushdoorwar.ahaarly.core.storage.StorageSpace
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import androidx.core.content.FileProvider
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.data.catalog.labelPhotoBarcodes
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class CameraTarget(val file: File, val uri: Uri)

class PhotoStore(private val context: Context) {
    /** PK-04: read the locally retained photo; only decoded GTINs leave the scanner. */
    internal suspend fun decodedBarcodes(file: File): Set<String> = labelPhotoBarcodes(context, file)

    internal suspend fun readLabel(file: File) = readLabelPhoto(context, file)

    private val images = File(context.filesDir, "images")
    // DC-17: staged draft photos live in app files so a saved draft keeps them after the app is ended.
    private val drafts = File(context.filesDir, "draft-photos")
    private val cameraDir = File(context.cacheDir, "camera")
    private val profileDir = File(context.filesDir, "profile")
    private val retentionLock = Mutex()

    /** APP-9: run temp directory cleanup on Dispatchers.IO rather than during Application.onCreate. */
    internal fun cleanupTempFiles() {
        File(context.cacheDir, "draft-photos").deleteRecursively()
        cameraDir.listFiles().orEmpty().forEach(File::delete)
    }

    /** ST-29: the meal photos still kept on this phone. */
    internal fun keptCount(): Int = images.walkTopDown().count(File::isFile)

    /** DC-17: a staged photo by file name, as kept in a saved draft. */
    fun draftPhoto(name: String): File = File(drafts, name)

    /** DC-17: removes staged photos that no saved draft refers to. */
    fun pruneDraftPhotos(keep: Set<String>) {
        drafts.listFiles().orEmpty().filter { it.name !in keep }.forEach(File::delete)
    }

    fun cameraTarget(): CameraTarget {
        cameraDir.mkdirs()
        val file = File.createTempFile("photo-", ".jpg", cameraDir)
        return CameraTarget(file, FileProvider.getUriForFile(context, "${context.packageName}.photos", file))
    }

    fun deleteCameraTarget(uri: Uri) {
        uri.lastPathSegment?.let { File(cameraDir, it).delete() }
    }

    /** DC-11: software decoder applies EXIF orientation, and a new JPEG keeps no metadata. */
    suspend fun stage(uri: Uri): File = withContext(Dispatchers.IO) {
        drafts.mkdirs()
        val target = File(drafts, "${UUID.randomUUID()}.jpg")
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val (width, height) = PhotoPolicy.dimensions(info.size.width, info.size.height)
            decoder.setTargetSize(width, height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try {
            target.outputStream().use {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it)) throw IOException()
            }
            target
        } catch (e: IOException) {
            target.delete()
            throw PhotoStorageFull(e)
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun retain(day: LocalDate, files: List<File>): List<String> = withContext(Dispatchers.IO) {
        val paths = files.map { "$day/${it.name}" }
        try {
            files.zip(paths).forEach { (staged, path) -> staged.copyTo(file(path), overwrite = true) }
            paths
        } catch (e: IOException) {
            paths.forEach { file(it).delete() }
            throw if (StorageSpace.isFull(e)) PhotoStorageFull(e) else e
        }
    }

    fun file(relativePath: String): File = File(images, relativePath)

    suspend fun stageRetained(paths: List<String>): List<File> = withContext(Dispatchers.IO) {
        keepRetainedPhotos { copyIntoDrafts(paths.map(::file)) }
    }

    /** FU-07: the My Foods chat keeps its photos in the staging folder already, so each draft gets its own copy. */
    suspend fun copyStaged(files: List<File>): List<File> = withContext(Dispatchers.IO) { copyIntoDrafts(files) }

    private fun copyIntoDrafts(sources: List<File>): List<File> {
        drafts.mkdirs()
        val copies = mutableListOf<File>()
        try {
            for (source in sources) {
                if (!source.isFile) continue
                val target = File(drafts, "${UUID.randomUUID()}.jpg")
                copies += target
                source.copyTo(target)
            }
            return copies
        } catch (error: Exception) {
            copies.forEach(File::delete)
            throw error
        }
    }

    fun profilePhoto(filename: String): File = File(profileDir, filename)

    suspend fun <T> keepRetainedPhotos(action: suspend () -> T): T = retentionLock.withLock { action() }

    /** PR-06: orient, centre-crop and strip metadata by encoding a new JPEG. */
    suspend fun saveProfilePhoto(uri: Uri): File = withContext(Dispatchers.IO) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val (width, height) = info.size.width to info.size.height
            val edge = minOf(width, height, 512)
            val scale = edge.toDouble() / minOf(width, height)
            val scaledWidth = (width * scale).roundToInt()
            val scaledHeight = (height * scale).roundToInt()
            val left = (scaledWidth - edge) / 2
            val top = (scaledHeight - edge) / 2
            decoder.setTargetSize(scaledWidth, scaledHeight)
            decoder.crop = Rect(left, top, left + edge, top + edge)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try {
            profileDir.mkdirs()
            val file = File.createTempFile("avatar-", ".jpg", profileDir)
            try {
                file.outputStream().use { if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it)) throw IOException() }
                file
            } catch (e: IOException) {
                file.delete()
                throw e
            }
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun prune(today: LocalDate, retentionDays: Int) = withContext(Dispatchers.IO) {
        keepRetainedPhotos {
            images.listFiles().orEmpty().forEach { dir ->
                val day = try {
                    LocalDate.parse(dir.name)
                } catch (_: DateTimeParseException) {
                    return@forEach
                }
                if (PhotoPolicy.expired(day, today, retentionDays)) dir.deleteRecursively()
            }
        }
    }
}
