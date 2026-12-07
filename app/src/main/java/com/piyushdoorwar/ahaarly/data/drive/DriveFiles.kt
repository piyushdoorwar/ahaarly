package com.piyushdoorwar.ahaarly.data.drive

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URI
import java.net.URLEncoder
import java.time.Instant
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class DriveFailure private constructor(message: String) : IOException(message) {
    companion object {
        val ACCESS get() = DriveFailure("Access was removed; connect again.")
        val FULL get() = DriveFailure("Drive is full.")
        val UNAVAILABLE get() = DriveFailure("Google Drive is temporarily unavailable.")
    }
}

@Serializable
internal data class DriveBackupFile(
    val id: String,
    val name: String,
    val createdTime: String? = null,
    val size: String? = null,
    val appProperties: Map<String, String> = emptyMap(),
) {
    val created get() = createdTime?.let(Instant::parse) ?: Instant.EPOCH
    val bytes get() = size?.toLongOrNull() ?: 0
    val fingerprint get() = appProperties["fingerprint"]
}

@Serializable
private data class FilePage(val files: List<DriveBackupFile> = emptyList(), val nextPageToken: String? = null)

@Serializable
private data class DriveError(val error: Detail) {
    @Serializable data class Detail(val errors: List<Reason> = emptyList())
    @Serializable data class Reason(val reason: String)
}

/** BK-10..BK-17: Drive v3 requests are limited to app-created folders and backup files. */
internal class DriveFiles(private val accessToken: String) {
    private val json = Json { ignoreUnknownKeys = true }

    fun folders() = list("mimeType = '$FOLDER_TYPE' and appProperties has { key='kind' and value='ahaarly-folder' }")
    fun createFolder(): DriveBackupFile = call("POST", "$FILES?fields=$METADATA", metadata("Ahaarly backups", "ahaarly-folder", FOLDER_TYPE)) {
        json.decodeFromString<DriveBackupFile>(it.body())
    }

    fun backups(folders: List<DriveBackupFile>): List<DriveBackupFile> = folders.flatMap { folder ->
        list("'${folder.id}' in parents and appProperties has { key='kind' and value='ahaarly-backup' }")
    }.distinctBy(DriveBackupFile::id).sortedWith(compareByDescending(DriveBackupFile::created).thenByDescending(DriveBackupFile::id))

    private fun list(query: String): List<DriveBackupFile> = buildList {
        var pageToken: String? = null
        do {
            val page = call("GET", "$FILES?spaces=drive&pageSize=100&fields=nextPageToken,files($METADATA)" +
                "&q=${encoded("trashed = false and $query")}" +
                pageToken?.let { "&pageToken=${encoded(it)}" }.orEmpty()) {
                json.decodeFromString<FilePage>(it.body())
            }
            pageToken = page.nextPageToken
            addAll(page.files)
        } while (!pageToken.isNullOrBlank())
    }

    suspend fun upload(folderId: String, name: String, file: File, fingerprint: String): DriveBackupFile {
        val length = file.length()
        val location = call("POST", "$ORIGIN/upload/drive/v3/files?uploadType=resumable&fields=$METADATA",
            metadata(name, "ahaarly-backup", "application/json", folderId, fingerprint),
            headers = mapOf("X-Upload-Content-Type" to "application/json", "X-Upload-Content-Length" to length.toString())) {
            it.getHeaderField("Location") ?: throw DriveFailure.UNAVAILABLE
        }
        if (URI(location).path != "/upload/drive/v3/files") throw DriveFailure.UNAVAILABLE

        RandomAccessFile(file, "r").use { input ->
            var offset = 0L
            var disruptions = 0
            while (offset < length) {
                currentCoroutineContext().ensureActive()
                val end = minOf(offset + CHUNK_BYTES, length)
                val bytes = ByteArray((end - offset).toInt())
                input.seek(offset)
                input.readFully(bytes)
                val progress = try {
                    progress(location, "bytes $offset-${end - 1}/$length", bytes)
                } catch (e: IOException) {
                    if (e is DriveFailure || ++disruptions > 2) throw e
                    progress(location, "bytes */$length", ByteArray(0))
                }
                progress.file?.let { return it }
                if (progress.offset !in offset until length || progress.offset > end) throw DriveFailure.UNAVAILABLE
                if (progress.offset == offset && ++disruptions > 2) throw DriveFailure.UNAVAILABLE
                offset = progress.offset
            }
        }
        throw DriveFailure.UNAVAILABLE
    }

    private data class UploadProgress(val file: DriveBackupFile? = null, val offset: Long = 0)

    private fun progress(location: String, range: String, bytes: ByteArray): UploadProgress =
        call("PUT", location, bytes, mapOf("Content-Range" to range), allowIncomplete = true) { response ->
            if (response.responseCode == 308) {
                val rangeEnd = response.getHeaderField("Range")?.removePrefix("bytes=0-")?.toLongOrNull()
                UploadProgress(offset = rangeEnd?.plus(1) ?: 0)
            } else {
                UploadProgress(file = json.decodeFromString(response.body()))
            }
        }

    suspend fun download(file: DriveBackupFile, destination: File) {
        val job = currentCoroutineContext()
        call("GET", "$FILES/${encoded(file.id)}?alt=media") { reply ->
            reply.inputStream.use { source ->
                destination.outputStream().buffered().use { output ->
                    val bytes = ByteArray(64 * 1024)
                    while (true) {
                        job.ensureActive()
                        val count = source.read(bytes)
                        if (count == -1) break
                        output.write(bytes, 0, count)
                    }
                }
            }
        }
    }

    fun delete(id: String) = call("DELETE", "$FILES/${encoded(id)}", allowMissing = true) {}

    private inline fun <T> call(
        method: String, url: String, body: ByteArray? = null, headers: Map<String, String> = emptyMap(),
        allowIncomplete: Boolean = false, allowMissing: Boolean = false, read: (HttpsURLConnection) -> T,
    ): T {
        val uri = URI(url)
        if (uri.scheme != "https" || uri.host != "www.googleapis.com" || uri.port !in setOf(-1, 443) ||
            uri.userInfo != null || uri.fragment != null) throw DriveFailure.UNAVAILABLE
        val request = (uri.toURL().openConnection() as HttpsURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
            headers.forEach(::setRequestProperty)
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(body.size)
            }
        }
        try {
            if (body != null) request.outputStream.use { it.write(body) }
            val status = request.responseCode
            if (status in 200..299 || (status == 308 && allowIncomplete) || (status == 404 && allowMissing)) return read(request)
            val errors = request.errorStream?.use { it.readNBytes(MAX_METADATA).decodeToString() }.orEmpty()
            val reasons = runCatching { json.decodeFromString<DriveError>(errors).error.errors.map { it.reason } }.getOrDefault(emptyList())
            throw when {
                "storageQuotaExceeded" in reasons -> DriveFailure.FULL
                status == 401 || reasons.any { it in setOf("insufficientPermissions", "authError") } -> DriveFailure.ACCESS
                status in 500..599 -> IOException("Google Drive request failed.")
                else -> DriveFailure.UNAVAILABLE
            }
        } finally {
            request.disconnect()
        }
    }

    private fun HttpsURLConnection.body(): String = inputStream.use {
        val bytes = it.readNBytes(MAX_METADATA + 1)
        if (bytes.size > MAX_METADATA) throw DriveFailure.UNAVAILABLE
        bytes.decodeToString()
    }

    private fun metadata(name: String, kind: String, type: String, parent: String? = null, fingerprint: String? = null) =
        buildJsonObject {
            put("name", name)
            put("mimeType", type)
            if (parent != null) put("parents", buildJsonArray { add(parent) })
            put("appProperties", buildJsonObject {
                put("kind", kind)
                if (fingerprint != null) put("fingerprint", fingerprint)
            })
        }.let { Json.encodeToString(JsonObject.serializer(), it).encodeToByteArray() }

    private fun encoded(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name())

    private companion object {
        const val ORIGIN = "https://www.googleapis.com"
        const val FILES = "$ORIGIN/drive/v3/files"
        const val METADATA = "id,name,createdTime,size,appProperties"
        const val FOLDER_TYPE = "application/vnd.google-apps.folder"
        const val CHUNK_BYTES = 1024 * 1024L
        const val MAX_METADATA = 128 * 1024
    }
}
