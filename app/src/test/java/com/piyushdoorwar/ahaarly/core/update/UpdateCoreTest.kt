package com.piyushdoorwar.ahaarly.core.update

import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCoreTest {
    @Test fun `UP-10 a live 426 requires an update and the strictest minimum wins`() {
        val gate = BackendVersionGate("0.0.1")
        assertNull(gate.currentRequirement())
        gate.rejected(AppVersion(0, 2, 10))
        gate.rejected(AppVersion(0, 0, 1))
        assertFalse(gate.currentRequirement()!!.accepts(AppVersion(0, 2, 9)))
        assertTrue(gate.currentRequirement()!!.accepts(AppVersion(0, 2, 10)))

        val unknown = BackendVersionGate("0.0.1")
        unknown.rejected(null)
        assertEquals(UpdateRequirement(null), unknown.currentRequirement())
    }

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
}

class PlayUpdatePolicyTest {
    private fun info(availability: Int = PlayAvailability.AVAILABLE, flexible: Boolean = true, immediate: Boolean = true) =
        PlayUpdateInfo(availability, 2300, flexible, immediate)

    @Test fun `UP-13 the check is due at most once every 24 hours`() {
        val now = Instant.parse("2026-12-19T10:00:00Z")
        assertTrue(PlayUpdatePolicy.isCheckDue(null, now))
        assertFalse(PlayUpdatePolicy.isCheckDue(now.minus(Duration.ofHours(23)), now))
        assertTrue(PlayUpdatePolicy.isCheckDue(now.minus(Duration.ofHours(24)), now))
        assertTrue("clock moved back", PlayUpdatePolicy.isCheckDue(now.plus(Duration.ofHours(1)), now))
    }

    @Test fun `UP-13 Later hides one version code and a newer one shows again`() {
        assertTrue(PlayUpdatePolicy.isDismissed(2300, 2300))
        assertFalse(PlayUpdatePolicy.isDismissed(2301, 2300))
        assertFalse(PlayUpdatePolicy.isDismissed(2300, null))
    }

    @Test fun `UP-13 flexible by default and nothing when Play has no update`() {
        assertEquals(PlayUpdateRoute.FLEXIBLE, PlayUpdatePolicy.route(info(), required = false))
        assertEquals(PlayUpdateRoute.NONE, PlayUpdatePolicy.route(info(flexible = false), required = false))
        assertEquals(PlayUpdateRoute.NONE, PlayUpdatePolicy.route(info(PlayAvailability.NOT_AVAILABLE), required = false))
        assertEquals(PlayUpdateRoute.NONE, PlayUpdatePolicy.route(info(PlayAvailability.UNKNOWN), required = false))
        assertEquals("a sideload or debug build reports nothing", PlayUpdateRoute.NONE, PlayUpdatePolicy.route(null, required = false))
    }

    @Test fun `UP-13 immediate only for the UP-10 gate, else the Play listing`() {
        assertEquals(PlayUpdateRoute.IMMEDIATE, PlayUpdatePolicy.route(info(), required = true))
        assertEquals(PlayUpdateRoute.IMMEDIATE, PlayUpdatePolicy.route(info(PlayAvailability.IN_PROGRESS), required = true))
        assertEquals(PlayUpdateRoute.LISTING, PlayUpdatePolicy.route(info(immediate = false), required = true))
        assertEquals(PlayUpdateRoute.LISTING, PlayUpdatePolicy.route(info(PlayAvailability.NOT_AVAILABLE), required = true))
        assertEquals(PlayUpdateRoute.LISTING, PlayUpdatePolicy.route(null, required = true))
        assertEquals("an available update alone never forces immediate", PlayUpdateRoute.FLEXIBLE,
            PlayUpdatePolicy.route(info(), required = false))
    }

    @Test fun `UP-13 the status messages`() {
        assertEquals("Checking for updates\u2026", PlayUpdateCopy.status(PlayUpdateState.Idle, true, true, null))
        assertEquals("Could not check for updates", PlayUpdateCopy.status(PlayUpdateState.Idle, false, false, PlayUpdateCopy.CHECK_FAILED))
        assertEquals("Up to date", PlayUpdateCopy.status(PlayUpdateState.Idle, true, false, null))
        assertNull(PlayUpdateCopy.status(PlayUpdateState.Idle, false, false, null))
        assertEquals("Update available", PlayUpdateCopy.status(PlayUpdateState.Available(1), true, false, null))
        assertEquals("Downloading", PlayUpdateCopy.status(PlayUpdateState.Downloading(1, 0.5f), true, false, null))
        assertEquals("Ready to restart", PlayUpdateCopy.status(PlayUpdateState.Ready(1), true, false, null))
        assertEquals("Update cancelled", PlayUpdateCopy.status(PlayUpdateState.Failed(1, PlayUpdateCopy.CANCELLED), true, false, null))
        assertEquals("A new version of Ahaarly is available", PlayUpdateCopy.AVAILABLE)
        assertEquals("Update ready", PlayUpdateCopy.READY)
        assertEquals("Update could not be installed", PlayUpdateCopy.FAILED)
    }

    @Test fun `UP-13 Play flow result codes`() {
        assertEquals(PlayFlowResult.ACCEPTED, PlayFlowResult.fromCode(-1))
        assertEquals(PlayFlowResult.CANCELLED, PlayFlowResult.fromCode(0))
        assertEquals(PlayFlowResult.FAILED, PlayFlowResult.fromCode(1))
    }

    @Test fun `UP-13 Play constants match the In-App Updates library`() {
        assertEquals(2, PlayAvailability.AVAILABLE)
        assertEquals(3, PlayAvailability.IN_PROGRESS)
        assertEquals(2, PlayInstall.DOWNLOADING)
        assertEquals(11, PlayInstall.DOWNLOADED)
        assertEquals(6, PlayInstall.CANCELED)
        assertEquals(5, PlayInstall.FAILED)
        assertEquals(0, PlayUpdateType.FLEXIBLE)
        assertEquals(1, PlayUpdateType.IMMEDIATE)
    }
}

class PlayUpdateFlowTest {
    private class FakePlay(var answer: PlayUpdateInfo? = null) : PlayUpdateSource {
        var asked = 0
        var completed = 0
        override suspend fun info(): PlayUpdateInfo { asked++; return answer ?: error("Play unavailable") }
        override fun complete() { completed++ }
    }

    private class FakePrefs : PlayUpdatePrefs {
        var last: Instant? = null
        var dismissed: Int? = null
        override suspend fun lastCheck() = last
        override suspend fun recordCheck(at: Instant) { last = at }
        override suspend fun dismissedVersionCode() = dismissed
        override suspend fun dismiss(versionCode: Int) { dismissed = versionCode }
    }

    private val now = Instant.parse("2026-12-19T10:00:00Z")
    private val available = PlayUpdateInfo(PlayAvailability.AVAILABLE, 2300, flexibleAllowed = true, immediateAllowed = true)

    private fun flow(play: FakePlay, prefs: FakePrefs = FakePrefs(), events: MutableList<String> = mutableListOf()) =
        PlayUpdateFlow(play, prefs, clock = { now }, onEvent = { events += it })

    @Test fun `UP-13 a fake Play drives the banner from available to ready to restarted`() = runBlocking {
        val play = FakePlay(available)
        val events = mutableListOf<String>()
        val flow = flow(play, events = events)
        flow.check(manual = false)
        assertEquals(PlayUpdateState.Available(2300), flow.banner.first())

        var started: Int? = null
        flow.update { started = it; true }
        assertEquals(PlayUpdateType.FLEXIBLE, started)
        flow.onFlowResult(PlayFlowResult.ACCEPTED)
        assertEquals(PlayUpdateState.Downloading(2300, null), flow.state.value)
        flow.onInstallState(PlayInstall.DOWNLOADING, 50, 200)
        assertEquals(PlayUpdateState.Downloading(2300, 0.25f), flow.state.value)
        flow.onInstallState(PlayInstall.DOWNLOADED, 200, 200)
        assertEquals(PlayUpdateState.Ready(2300), flow.state.value)
        flow.restart()
        assertEquals(1, play.completed)
        assertEquals(listOf("available", "installed"), events)
    }

    @Test fun `UP-13 cancelled at Play's prompt offers Try again, and so does a failure`() = runBlocking {
        val events = mutableListOf<String>()
        val flow = flow(FakePlay(available), events = events)
        flow.check(manual = false)
        flow.update { true }
        flow.onFlowResult(PlayFlowResult.CANCELLED)
        assertEquals(PlayUpdateState.Failed(2300, "Update cancelled"), flow.state.value)

        flow.update { true }
        flow.onFlowResult(PlayFlowResult.ACCEPTED)
        flow.onInstallState(PlayInstall.FAILED, 0, 0)
        assertEquals(PlayUpdateState.Failed(2300, "Update could not be installed"), flow.state.value)

        flow.update { false }
        assertEquals(PlayUpdateState.Failed(2300, "Update could not be installed"), flow.state.value)
        assertEquals(listOf("available", "cancelled", "failed", "failed"), events)
    }

    @Test fun `UP-13 one update attempt at a time`() = runBlocking {
        val flow = flow(FakePlay(available))
        flow.check(manual = false)
        flow.update { true }
        flow.onFlowResult(PlayFlowResult.ACCEPTED)
        var startedAgain = false
        flow.update { startedAgain = true; true }
        assertFalse(startedAgain)
    }

    @Test fun `UP-13 Later hides that version code and a newer code shows again`() = runBlocking {
        val play = FakePlay(available)
        val prefs = FakePrefs()
        val flow = flow(play, prefs)
        flow.check(manual = false)
        flow.later()
        assertEquals(2300, prefs.dismissed)
        assertEquals(PlayUpdateState.Idle, flow.banner.first())
        assertEquals("Settings still shows it", PlayUpdateState.Available(2300), flow.state.value)

        play.answer = available.copy(versionCode = 2301)
        flow.check(manual = true)
        assertEquals(PlayUpdateState.Available(2301), flow.banner.first())

        prefs.last = null
        val restarted = flow(FakePlay(available), prefs)
        restarted.check(manual = false)
        assertEquals("the dismissal outlives the app", PlayUpdateState.Idle, restarted.banner.first())
    }

    @Test fun `UP-13 the automatic check runs once a day and is silent, the manual one says it failed`() = runBlocking {
        val play = FakePlay(null)
        val prefs = FakePrefs()
        val flow = flow(play, prefs)
        flow.check(manual = false)
        assertNull(flow.checkError.value)
        assertEquals(PlayUpdateState.Idle, flow.state.value)
        flow.check(manual = true)
        assertEquals("Could not check for updates", flow.checkError.value)

        play.answer = PlayUpdateInfo(PlayAvailability.NOT_AVAILABLE, 0, false, false)
        flow.check(manual = true)
        assertNull(flow.checkError.value)
        assertTrue(flow.checked.value)
        assertEquals(now, prefs.last)
        val asked = play.asked
        play.answer = available
        flow.check(manual = false)
        assertEquals("not due, so no new offer", PlayUpdateState.Idle, flow.state.value)
        assertEquals(asked + 1, play.asked)
    }

    @Test fun `UP-13 back in the foreground with a downloaded update, Restart shows again`() = runBlocking {
        val prefs = FakePrefs().apply { last = now }
        val play = FakePlay(available.copy(installStatus = PlayInstall.DOWNLOADED))
        val flow = flow(play, prefs)
        flow.check(manual = false)
        assertEquals(PlayUpdateState.Ready(2300), flow.banner.first())
    }

    @Test fun `UP-13 a required update runs the immediate flow or opens the listing`() = runBlocking {
        var started: Int? = null
        assertEquals(PlayUpdateRoute.IMMEDIATE, flow(FakePlay(available)).required { started = it; true })
        assertEquals(PlayUpdateType.IMMEDIATE, started)
        assertEquals(PlayUpdateRoute.LISTING, flow(FakePlay(available.copy(immediateAllowed = false))).required { true })
        assertEquals(PlayUpdateRoute.LISTING, flow(FakePlay(null)).required { true })
        assertEquals(PlayUpdateRoute.LISTING, flow(FakePlay(available)).required { false })
    }
}
