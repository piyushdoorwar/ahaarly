package com.piyushdoorwar.ahaarly.core.update

import java.net.URI

/** UP-08: the only places the updater talks to. */
object UpdateUrls {
    const val MANIFEST_URL = "https://ahaarly.piyushdoorwar.com/latest.json"

    private val manifestHosts = setOf("ahaarly.piyushdoorwar.com")
    private val apkHosts = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    fun isAllowedManifestUrl(url: String): Boolean = httpsHost(url) in manifestHosts

    /** Checked for the APK URL and again for every redirect hop. */
    fun isAllowedApkUrl(url: String): Boolean {
        if (httpsHost(url) in apkHosts) return true
        if (httpsHost(url) !in manifestHosts) return false
        val path = URI(url).rawPath ?: return false
        return firstPartyApk.matches(path)
    }

    private val firstPartyApk = Regex("/downloads/ahaarly-[0-9]+\\.[0-9]+\\.[0-9]+\\.apk")

    private fun httpsHost(url: String): String? = runCatching {
        val uri = URI(url)
        if (uri.scheme != "https" || uri.userInfo != null) null else uri.host?.lowercase()
    }.getOrNull()
}
