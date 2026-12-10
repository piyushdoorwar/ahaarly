package com.piyushdoorwar.ahaarly.core.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** SU-05: the site's `latest.json`. Only validated instances leave [parse]. */
@Serializable
data class LatestRelease(
    val schema: Int,
    val version: String,
    val tag: String,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("apk_url") val apkUrl: String,
    @SerialName("apk_sha256") val apkSha256: String,
    @SerialName("apk_size") val apkSize: Long,
    @SerialName("notes_url") val notesUrl: String? = null,
    val notes: String? = null,
    @SerialName("min_supported") val minSupported: String? = null,
) {
    val appVersion: AppVersion get() = requireNotNull(AppVersion.parse(version))
    val minimumVersion: AppVersion? get() = AppVersion.parse(minSupported)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val SHA256 = Regex("^[0-9a-f]{64}$")
        private const val MAX_APK_BYTES = 200L * 1024 * 1024

        /** Returns null for an empty manifest (`{}`), an unknown schema, or anything invalid. */
        fun parse(text: String): LatestRelease? {
            val r = runCatching { json.decodeFromString<LatestRelease>(text) }.getOrNull() ?: return null
            val valid = r.schema == 1 &&
                AppVersion.parse(r.version) != null &&
                r.tag == "v${r.version}" &&
                UpdateUrls.isAllowedApkUrl(r.apkUrl) &&
                SHA256.matches(r.apkSha256) &&
                r.apkSize in 1..MAX_APK_BYTES
            return if (valid) r else null
        }
    }
}
