package com.piyushdoorwar.ahaarly.data.update

import com.piyushdoorwar.ahaarly.core.update.LatestRelease
import com.piyushdoorwar.ahaarly.core.update.UpdateUrls
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** UP-01, UP-04, UP-08: fetches the manifest and the APK. Logs nothing about content. */
class UpdateClient(private val userAgent: String) {

    class IntegrityException(message: String) : IOException(message)
    class HttpFailure(val status: Int) : IOException("HTTP $status")

    suspend fun fetchLatest(): LatestRelease? = withContext(Dispatchers.IO) {
        val body = open(UpdateUrls.MANIFEST_URL, UpdateUrls::isAllowedManifestUrl).use { conn ->
            conn.inputStream.use { it.readBytes(MAX_MANIFEST_BYTES) }
        }
        LatestRelease.parse(body.decodeToString())
    }

    /**
     * Downloads to [target], reporting progress 0..1, and verifies size and SHA-256.
     * Deletes the file and throws on any mismatch.
     */
    suspend fun downloadApk(release: LatestRelease, target: File, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            target.parentFile?.mkdirs()
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            try {
                open(release.apkUrl, UpdateUrls::isAllowedApkUrl).use { conn ->
                    conn.inputStream.use { input ->
                        target.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > release.apkSize) throw IntegrityException("larger than expected")
                                digest.update(buf, 0, n)
                                out.write(buf, 0, n)
                                onProgress(total.toFloat() / release.apkSize)
                            }
                        }
                    }
                }
                val hex = digest.digest().joinToString("") { "%02x".format(it) }
                if (total != release.apkSize || hex != release.apkSha256) throw IntegrityException("checksum mismatch")
            } catch (e: Exception) {
                target.delete()
                throw e
            }
        }

    /** Follows up to 5 redirects by hand so every hop is checked against the allow-list. */
    private fun open(start: String, allowed: (String) -> Boolean): Connection {
        var url = start
        repeat(MAX_REDIRECTS + 1) {
            if (!allowed(url)) throw IOException("blocked host")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept-Encoding", "identity")
            }
            var handedOff = false
            try {
                when (val code = conn.responseCode) {
                    in 200..299 -> {
                        handedOff = true
                        return Connection(conn)
                    }
                    301, 302, 303, 307, 308 -> {
                        val next = conn.getHeaderField("Location") ?: throw IOException("redirect without location")
                        url = URL(URL(url), next).toString()
                    }
                    else -> throw HttpFailure(code)
                }
            } finally {
                if (!handedOff) conn.disconnect()
            }
        }
        throw IOException("too many redirects")
    }

    class Connection(private val conn: HttpURLConnection) : AutoCloseable {
        val inputStream get() = conn.inputStream
        override fun close() = conn.disconnect()
    }

    private fun java.io.InputStream.readBytes(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            if (out.size() + n > limit) throw IOException("manifest too large")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private companion object {
        const val MAX_REDIRECTS = 5
        const val MAX_MANIFEST_BYTES = 64 * 1024
    }
}
