package com.piyushdoorwar.ahaarly.core.update

import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCoreTest {
    @Test fun `RL-27 the shared release manifest is accepted by the Android parser`() {
        val text = checkNotNull(javaClass.getResourceAsStream("/contracts/release.json"))
            .bufferedReader().use { it.readText() }
        val release = checkNotNull(LatestRelease.parse(text))
        assertEquals(AppVersion(0, 2, 11), release.appVersion)
        assertEquals(AppVersion(0, 2, 10), release.minimumVersion)
        assertEquals("v0.2.11", release.tag)
        assertEquals("https://github.com/piyushdoorwar/ahaarly/releases/download/v0.2.11/ahaarly-0.2.11.apk", release.apkUrl)
        assertEquals("a".repeat(64), release.apkSha256)
        assertEquals(1254439L, release.apkSize)
        assertEquals("2026-12-08T10:00:00Z", release.publishedAt)
        assertEquals("Invented release", release.notes)
    }

    @Test fun `UP-10 a manifest minimum blocks only releases below it`() {
        val release = LatestRelease.parse(manifest().dropLast(1) + ""","min_supported":"0.0.2"}""")!!
        val old = BackendVersionGate("0.0.1")
        old.readManifest(release.minimumVersion)
        assertEquals(UpdateRequirement(AppVersion(0, 0, 2)), old.currentRequirement())
        assertFalse(old.currentRequirement()!!.accepts(AppVersion(0, 0, 1)))
        assertTrue(old.currentRequirement()!!.accepts(release.appVersion))
        for (version in listOf("0.0.2", "0.0.10", "0.0.0-dev")) {
            val gate = BackendVersionGate(version)
            gate.readManifest(release.minimumVersion)
            assertNull(gate.currentRequirement())
        }
    }

    @Test fun `UP-10 a live 426 overrides a stale manifest`() {
        val gate = BackendVersionGate("0.0.1")
        gate.rejected(AppVersion(0, 2, 10))
        gate.readManifest(AppVersion(0, 0, 1))
        assertFalse(gate.currentRequirement()!!.accepts(AppVersion(0, 2, 9)))
        assertTrue(gate.currentRequirement()!!.accepts(AppVersion(0, 2, 10)))

        val unknown = BackendVersionGate("0.0.1")
        unknown.rejected(null)
        assertEquals(UpdateRequirement(null), unknown.currentRequirement())
    }

    private val sha = "a".repeat(64)
    private fun manifest(
        version: String = "0.0.2",
        tag: String = "v$version",
        url: String = "https://github.com/piyushdoorwar/ahaarly/releases/download/v$version/ahaarly-$version.apk",
        hash: String = sha,
        size: Long = 1_254_439,
        schema: Int = 1,
    ) = """{"schema":$schema,"version":"$version","tag":"$tag","published_at":"2026-12-08T10:00:00Z",
        "apk_url":"$url","apk_sha256":"$hash","apk_size":$size,"notes_url":null,"notes":"x","extra":1}"""

    // UP-02
    @Test fun `UP-02 versions compare numerically per part`() {
        assertTrue(AppVersion.parse("0.0.10")!! > AppVersion.parse("0.0.9")!!)
        assertTrue(AppVersion.parse("1.0.0")!! > AppVersion.parse("0.99.99")!!)
        assertEquals(AppVersion(1, 2, 3), AppVersion.parse("v1.2.3"))
    }

    @Test fun `UP-02 malformed and dev versions do not parse`() {
        listOf(null, "", "0.0.0-dev", "1.2", "1.2.3.4", "a.b.c", "1.2.3 beta").forEach {
            assertNull(it, AppVersion.parse(it))
        }
    }

    // UP-02, UP-03
    @Test fun `UP-02 dev build never offers`() =
        assertFalse(UpdatePolicy.shouldOffer("0.0.0-dev", AppVersion(9, 9, 9), null))

    @Test fun `UP-03 newer release is offered, same or older is not`() {
        assertTrue(UpdatePolicy.shouldOffer("0.0.1", AppVersion(0, 0, 2), null))
        assertFalse(UpdatePolicy.shouldOffer("0.0.2", AppVersion(0, 0, 2), null))
        assertFalse(UpdatePolicy.shouldOffer("0.1.0", AppVersion(0, 0, 9), null))
    }

    @Test fun `UP-03 Later hides only that version`() {
        assertFalse(UpdatePolicy.shouldOffer("0.0.1", AppVersion(0, 0, 2), "0.0.2"))
        assertTrue(UpdatePolicy.shouldOffer("0.0.1", AppVersion(0, 0, 3), "0.0.2"))
    }

    @Test fun `UP-03a a release dismissed from chat is still installable from Settings`() {
        val latest = AppVersion(0, 0, 2)
        assertFalse(UpdatePolicy.shouldOffer("0.0.1", latest, "0.0.2"))
        assertTrue(UpdatePolicy.isInstallable("0.0.1", latest))
        assertFalse(UpdatePolicy.isInstallable("0.0.2", latest))
        assertFalse(UpdatePolicy.isInstallable("0.0.0-dev", latest))
    }

    // UP-01
    @Test fun `UP-01 check is due once a day`() {
        val now = Instant.parse("2026-12-08T10:00:00Z")
        assertTrue(UpdatePolicy.isCheckDue(null, now))
        assertFalse(UpdatePolicy.isCheckDue(now.minus(Duration.ofHours(23)), now))
        assertTrue(UpdatePolicy.isCheckDue(now.minus(Duration.ofHours(24)), now))
        assertTrue("clock moved back", UpdatePolicy.isCheckDue(now.plus(Duration.ofHours(1)), now))
    }

    // UP-08
    @Test fun `UP-08 only allowed https hosts`() {
        assertTrue(UpdateUrls.isAllowedManifestUrl(UpdateUrls.MANIFEST_URL))
        assertFalse(UpdateUrls.isAllowedManifestUrl("http://ahaarly.piyushdoorwar.com/latest.json"))
        assertFalse(UpdateUrls.isAllowedManifestUrl("https://evil.example/latest.json"))
        assertTrue(UpdateUrls.isAllowedApkUrl("https://github.com/piyushdoorwar/ahaarly/releases/download/v1.0.0/a.apk"))
        assertTrue(UpdateUrls.isAllowedApkUrl("https://release-assets.githubusercontent.com/x?sig=1"))
        assertTrue(UpdateUrls.isAllowedApkUrl("https://ahaarly.piyushdoorwar.com/downloads/ahaarly-1.0.0.apk"))
        assertTrue(UpdateUrls.isAllowedApkUrl("https://ahaarly.piyushdoorwar.com/downloads/ahaarly-0.12.34.apk"))
        assertFalse(UpdateUrls.isAllowedApkUrl("http://ahaarly.piyushdoorwar.com/downloads/ahaarly-1.0.0.apk"))
        assertFalse(UpdateUrls.isAllowedApkUrl("https://ahaarly.piyushdoorwar.com/latest.json"))
        assertFalse(UpdateUrls.isAllowedApkUrl("https://ahaarly.piyushdoorwar.com/downloads/../other.apk"))
        assertFalse(UpdateUrls.isAllowedApkUrl("https://ahaarly.piyushdoorwar.com/downloads/%2e%2e/ahaarly-1.0.0.apk"))
        assertFalse(UpdateUrls.isAllowedApkUrl("https://ahaarly.piyushdoorwar.com/downloads/ahaarly-1.0.0-rc1.apk"))
        assertFalse(UpdateUrls.isAllowedApkUrl("https://github.com.evil.example/a.apk"))
        assertFalse(UpdateUrls.isAllowedApkUrl("https://user@github.com/a.apk"))
        assertFalse(UpdateUrls.isAllowedApkUrl("not a url"))
    }

    // SU-05 / UP-04
    @Test fun `SU-05 valid manifest parses and ignores unknown keys`() {
        val r = LatestRelease.parse(manifest())
        assertNotNull(r)
        r!!
        assertEquals(AppVersion(0, 0, 2), r.appVersion)
        assertEquals(sha, r.apkSha256)
        assertNotNull(
            "PB-09 transition manifest accepts first-party download URL",
            LatestRelease.parse(manifest(url = "https://ahaarly.piyushdoorwar.com/downloads/ahaarly-0.0.2.apk")),
        )
    }

    @Test fun `SU-05 empty or invalid manifests are rejected`() {
        assertNull(LatestRelease.parse("{}"))
        assertNull(LatestRelease.parse("not json"))
        assertNull(LatestRelease.parse(manifest(schema = 2)))
        assertNull(LatestRelease.parse(manifest(version = "0.0.2-rc1")))
        assertNull(LatestRelease.parse(manifest(tag = "v9.9.9")))
        assertNull(LatestRelease.parse(manifest(url = "https://evil.example/a.apk")))
        assertNull(LatestRelease.parse(manifest(hash = "ABC")))
        assertNull(LatestRelease.parse(manifest(size = 0)))
    }
}

class InstallOutcomeTest {
    @Test fun `UP-04a installer statuses map to banner messages`() {
        assertEquals(InstallOutcome.Succeeded, InstallOutcome.fromStatus(0))
        assertEquals(InstallOutcome.Failed("Update cancelled", canRetry = true), InstallOutcome.fromStatus(3))
        val conflict = InstallOutcome.fromStatus(5) as InstallOutcome.Failed
        assertFalse(conflict.canRetry)
        assertTrue(conflict.message.contains("different key"))
        assertEquals(InstallOutcome.Failed("Update could not be installed", canRetry = true), InstallOutcome.fromStatus(1))
    }

    @Test fun `UP-04a status constants match the Android SDK`() {
        // Values of android.content.pm.PackageInstaller.STATUS_*; they are frozen public API.
        assertEquals(0, InstallOutcome.STATUS_SUCCESS)
        assertEquals(3, InstallOutcome.STATUS_FAILURE_ABORTED)
        assertEquals(5, InstallOutcome.STATUS_FAILURE_CONFLICT)
        assertEquals(7, InstallOutcome.STATUS_FAILURE_INCOMPATIBLE)
    }
}
