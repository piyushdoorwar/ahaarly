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
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class DriveFailure private constructor(
    message: String,
    val retryable: Boolean,
    val diagnosticCode: String,
) : IOException(message) {
    companion object {
        val ACCESS get() = DriveFailure("Access was removed; connect again.", false, "permission_denied")
        val FULL get() = DriveFailure("Drive is full.", false, "http_403")
        val UNAVAILABLE get() = DriveFailure("Google Drive is temporarily unavailable.", true, "unexpected")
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

/** Narrow boundary for the real Drive adapter and deterministic integration fixtures. */
internal interface DriveSyncFiles {
    fun backups(): List<DriveBackupFile>
    fun syncObjects(): List<DriveBackupFile>
    fun syncObject(name: String): DriveBackupFile?
    suspend fun uploadSync(name: String, file: File, fingerprint: String, mime: String,
        device: String, existing: DriveBackupFile?, onAcknowledged: (Long) -> Unit = {}): DriveBackupFile
    suspend fun download(file: DriveBackupFile, destination: File, maxBytes: Long = Long.MAX_VALUE)
    fun delete(id: String)
}

/** BK-10..BK-17: Drive v3 requests are limited to the app's hidden backup files. */
internal class DriveFiles(private val accessToken: String) : DriveSyncFiles {
    private val json = Json { ignoreUnknownKeys = true }

    override fun backups(): List<DriveBackupFile> =
        list("appProperties has { key='kind' and value='$BACKUP_KIND' }")

    override fun syncObjects(): List<DriveBackupFile> =
        list("appProperties has { key='kind' and value='$SYNC_KIND' }")

    override fun syncObject(name: String): DriveBackupFile? {
        require(name.matches(Regex("[a-z0-9.-]{1,150}")))
        val matches = list("appProperties has { key='kind' and value='$SYNC_KIND' } and name='$name'")
        if (matches.size > 1) throw DriveFailure.UNAVAILABLE
        return matches.singleOrNull()
    }

    private fun list(filter: String): List<DriveBackupFile> {
        val query = encoded("trashed = false and ($filter)")
        return buildList {
            var pageToken: String? = null
            do {
                val url = "$FILES?spaces=$APP_DATA_FOLDER&pageSize=100&fields=nextPageToken,files($METADATA)&q=$query" +
                    pageToken?.let { "&pageToken=${encoded(it)}" }.orEmpty()
                val page = call("GET", url) { json.decodeFromString<FilePage>(it.body()) }
                pageToken = page.nextPageToken
                addAll(page.files)
            } while (!pageToken.isNullOrBlank())
        }.distinctBy(DriveBackupFile::id)
            .sortedWith(compareByDescending(DriveBackupFile::created).thenByDescending(DriveBackupFile::id))
    }

    suspend fun upload(name: String, file: File, fingerprint: String, onAcknowledged: (Long) -> Unit = {}): DriveBackupFile =
        uploadObject(name, file, fingerprint, "application/json", BACKUP_KIND, onAcknowledged = onAcknowledged)

    override suspend fun uploadSync(
        name: String, file: File, fingerprint: String, mime: String,
        device: String, existing: DriveBackupFile?, onAcknowledged: (Long) -> Unit,
    ): DriveBackupFile = uploadObject(name, file, fingerprint, mime, SYNC_KIND, device, existing, onAcknowledged)

    private suspend fun uploadObject(
        name: String, file: File, fingerprint: String, mime: String, kind: String,
        device: String? = null, existing: DriveBackupFile? = null, onAcknowledged: (Long) -> Unit = {},
    ): DriveBackupFile {
        val length = file.length()
        val path = "/upload/drive/v3/files" + (existing?.let { "/${encoded(it.id)}" } ?: "")
        val location = call(if (existing == null) "POST" else "PATCH",
            "$ORIGIN$path?uploadType=resumable&fields=$METADATA",
            metadata(name, fingerprint, mime, kind, device, existing == null),
            headers = mapOf("X-Upload-Content-Type" to mime, "X-Upload-Content-Length" to length.toString())) {
            it.getHeaderField("Location") ?: throw DriveFailure.UNAVAILABLE
        }
        if (URI(location).path !in setOf("/upload/drive/v3/files", path)) throw DriveFailure.UNAVAILABLE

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
                    progress(location, "bytes $offset-${end - 1}/$length", bytes, mime)
                } catch (e: IOException) {
                    if (e is DriveFailure || ++disruptions > 2) throw e
                    progress(location, "bytes */$length", ByteArray(0), mime)
                }
                progress.file?.let { return it }
                if (progress.offset !in offset until length || progress.offset > end) throw DriveFailure.UNAVAILABLE
                if (progress.offset == offset && ++disruptions > 2) throw DriveFailure.UNAVAILABLE
                offset = progress.offset
                onAcknowledged(offset)
            }
        }
        throw DriveFailure.UNAVAILABLE
    }

    private data class UploadProgress(val file: DriveBackupFile? = null, val offset: Long = 0)

    private fun progress(location: String, range: String, bytes: ByteArray, mime: String): UploadProgress =
        call("PUT", location, bytes, mapOf("Content-Range" to range, "Content-Type" to mime), allowIncomplete = true) { response ->
            if (response.responseCode == 308) {
                val rangeEnd = response.getHeaderField("Range")?.removePrefix("bytes=0-")?.toLongOrNull()
                UploadProgress(offset = rangeEnd?.plus(1) ?: 0)
            } else {
                UploadProgress(file = json.decodeFromString(response.body()))
            }
        }

    override suspend fun download(file: DriveBackupFile, destination: File, maxBytes: Long) {
        val job = currentCoroutineContext()
        call("GET", "$FILES/${encoded(file.id)}?alt=media") { reply ->
            reply.inputStream.use { source ->
                destination.outputStream().buffered().use { output ->
                    val bytes = ByteArray(64 * 1024)
                    var written = 0L
                    while (true) {
                        job.ensureActive()
                        val count = source.read(bytes)
                        if (count == -1) break
                        written += count
                        if (written > maxBytes) throw InvalidSyncFile("A backup file is too large.")
                        output.write(bytes, 0, count)
                    }
                }
            }
        }
    }

    override fun delete(id: String) = call("DELETE", "$FILES/${encoded(id)}", allowMissing = true) {}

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
                if ("Content-Type" !in headers) setRequestProperty("Content-Type", "application/json")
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

    private fun metadata(
        name: String, fingerprint: String, mime: String, kind: String, device: String?, creating: Boolean,
    ) = buildJsonObject {
            put("name", name)
            put("mimeType", mime)
            if (creating) put("parents", buildJsonArray { add(APP_DATA_FOLDER) })
            put("appProperties", buildJsonObject {
                put("kind", kind)
                put("fingerprint", fingerprint)
                if (device != null) {
                    put("format", SYNC_FORMAT)
                    put("version", SYNC_VERSION.toString())
                    put("device", device)
                }
            })
        }.let { Json.encodeToString(JsonObject.serializer(), it).encodeToByteArray() }

    private fun encoded(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name())

    private companion object {
        const val ORIGIN = "https://www.googleapis.com"
        const val FILES = "$ORIGIN/drive/v3/files"
        const val METADATA = "id,name,createdTime,size,appProperties"
        const val APP_DATA_FOLDER = "appDataFolder"
        const val BACKUP_KIND = "ahaarly-backup"
        const val SYNC_KIND = "ahaarly-drive-sync"
        const val CHUNK_BYTES = 1024 * 1024L
        const val MAX_METADATA = 128 * 1024
    }
}
