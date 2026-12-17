package com.piyushdoorwar.ahaarly.core.update

import java.net.URI

/** UP-08: the only places the updater talks to. */
object UpdateUrls {
    const val MANIFEST_URL = "https://ahaarly.com/latest.json"

    private val manifestHosts = setOf("ahaarly.com")
    private val githubAssetCdnHosts = setOf(
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    fun isAllowedManifestUrl(url: String): Boolean = httpsHost(url) in manifestHosts

    /** Checked for the APK URL and again for every redirect hop. */
    fun isAllowedApkUrl(url: String): Boolean {
        val host = httpsHost(url) ?: return false
        if (host in githubAssetCdnHosts) return true
        val path = runCatching { URI(url).rawPath }.getOrNull() ?: return false
        if (host == "github.com") return githubReleaseApk.matches(path) && !path.contains("..")
        if (host !in manifestHosts) return false
        return firstPartyApk.matches(path)
    }

    private val githubReleaseApk = Regex("/piyushdoorwar/ahaarly/releases/download/[^/]+/[^/]+\\.apk")
    private val firstPartyApk = Regex("/downloads/ahaarly-[0-9]+\\.[0-9]+\\.[0-9]+\\.apk")

    private fun httpsHost(url: String): String? = runCatching {
        val uri = URI(url)
        if (uri.scheme != "https" || uri.userInfo != null) null else uri.host?.lowercase()
    }.getOrNull()
}
