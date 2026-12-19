package com.piyushdoorwar.ahaarly.core.update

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
    private fun info(availability: Int = PlayAvailability.AVAILABLE, immediate: Boolean = true) =
        PlayUpdateInfo(availability, 2300, immediate)

    @Test fun `UP-14 any newer version routes to the immediate update`() {
        assertEquals(PlayUpdateRoute.IMMEDIATE, PlayUpdatePolicy.route(info(), serverRequired = false))
        assertEquals(PlayUpdateRoute.IMMEDIATE, PlayUpdatePolicy.route(info(PlayAvailability.IN_PROGRESS), serverRequired = false))
        assertEquals(PlayUpdateRoute.IMMEDIATE, PlayUpdatePolicy.route(info(), serverRequired = true))
    }

    @Test fun `UP-14 the Play listing when Play does not allow an immediate update`() {
        assertEquals(PlayUpdateRoute.LISTING, PlayUpdatePolicy.route(info(immediate = false), serverRequired = false))
        assertEquals("UP-13 4 a 426 with nothing newer on Play", PlayUpdateRoute.LISTING,
            PlayUpdatePolicy.route(info(PlayAvailability.NOT_AVAILABLE), serverRequired = true))
        assertEquals(PlayUpdateRoute.LISTING, PlayUpdatePolicy.route(null, serverRequired = true))
    }

    @Test fun `UP-14 no update, no Play or an error never blocks`() {
        assertEquals(PlayUpdateRoute.NONE, PlayUpdatePolicy.route(info(PlayAvailability.NOT_AVAILABLE), serverRequired = false))
        assertEquals(PlayUpdateRoute.NONE, PlayUpdatePolicy.route(info(PlayAvailability.UNKNOWN), serverRequired = false))
        assertEquals("a sideload or debug build", PlayUpdateRoute.NONE, PlayUpdatePolicy.route(null, serverRequired = false))
        assertFalse(PlayUpdatePolicy.isNewer(null))
    }

    @Test fun `UP-14 the Settings statuses`() {
        assertEquals("Checking for updates\u2026", PlayUpdateCopy.status(PlayUpdateState.Idle, true, true, null))
        assertEquals("Could not check for updates", PlayUpdateCopy.status(PlayUpdateState.Idle, false, false, PlayUpdateCopy.CHECK_FAILED))
        assertEquals("Up to date", PlayUpdateCopy.status(PlayUpdateState.Idle, true, false, null))
        assertNull(PlayUpdateCopy.status(PlayUpdateState.Idle, false, false, null))
        assertEquals("Update required", PlayUpdateCopy.status(PlayUpdateState.Required(1, true), true, false, null))
    }

    @Test fun `UP-13 Play flow result codes`() {
        assertEquals(PlayFlowResult.ACCEPTED, PlayFlowResult.fromCode(-1))
        assertEquals(PlayFlowResult.CANCELLED, PlayFlowResult.fromCode(0))
        assertEquals(PlayFlowResult.FAILED, PlayFlowResult.fromCode(1))
    }

    @Test fun `UP-13 Play constants match the In-App Updates library`() {
        assertEquals(1, PlayAvailability.NOT_AVAILABLE)
        assertEquals(2, PlayAvailability.AVAILABLE)
        assertEquals(3, PlayAvailability.IN_PROGRESS)
        assertEquals(0, PlayUpdateType.FLEXIBLE)
        assertEquals(1, PlayUpdateType.IMMEDIATE)
    }
}

class PlayUpdateFlowTest {
    private class FakePlay(var answer: PlayUpdateInfo? = null) : PlayUpdateSource {
        var asked = 0
        override suspend fun info(): PlayUpdateInfo { asked++; return answer ?: error("Play unavailable") }
    }

    private val available = PlayUpdateInfo(PlayAvailability.AVAILABLE, 2300, immediateAllowed = true)
    private val none = PlayUpdateInfo(PlayAvailability.NOT_AVAILABLE, 0, immediateAllowed = false)

    private fun flow(play: FakePlay, events: MutableList<String> = mutableListOf()) =
        PlayUpdateFlow(play, onEvent = { events += it })

    @Test fun `UP-14 a newer version opens the Update Ahaarly screen, which starts Play's update`() = runBlocking {
        val events = mutableListOf<String>()
        val flow = flow(FakePlay(available), events)
        flow.check(manual = false)
        assertEquals(PlayUpdateState.Required(2300, immediateAllowed = true), flow.state.value)
        var started: Int? = null
        assertEquals(PlayUpdateRoute.IMMEDIATE, flow.update(serverRequired = false) { started = it; true })
        assertEquals(PlayUpdateType.IMMEDIATE, started)
        assertEquals(PlayUpdateState.Required(2300, true, message = null, autoStart = false), flow.state.value)
        flow.onFlowResult(PlayFlowResult.ACCEPTED)
        assertEquals(listOf("available", "installed"), events)
    }

    @Test fun `UP-14 a cancelled or failed update keeps the screen with Update`() = runBlocking {
        val events = mutableListOf<String>()
        val flow = flow(FakePlay(available), events)
        flow.check(manual = false)
        flow.update(serverRequired = false) { true }
        flow.onFlowResult(PlayFlowResult.CANCELLED)
        assertEquals(PlayUpdateState.Required(2300, true, "Update cancelled", autoStart = false), flow.state.value)

        flow.check(manual = false)
        assertEquals("coming back keeps the outcome and does not start again",
            PlayUpdateState.Required(2300, true, "Update cancelled", autoStart = false), flow.state.value)

        flow.update(serverRequired = false) { true }
        flow.onFlowResult(PlayFlowResult.FAILED)
        assertEquals("Update could not be installed", (flow.state.value as PlayUpdateState.Required).message)
        flow.update(serverRequired = false) { false }
        assertEquals("Update could not be installed", (flow.state.value as PlayUpdateState.Required).message)
        assertEquals(listOf("available", "cancelled", "failed", "failed"), events)
    }

    @Test fun `UP-14 the check runs on every start and foreground`() = runBlocking {
        val play = FakePlay(none)
        val flow = flow(play)
        flow.check(manual = false)
        flow.check(manual = false)
        assertEquals(2, play.asked)
        assertEquals(PlayUpdateState.Idle, flow.state.value)
        play.answer = available
        flow.check(manual = false)
        assertTrue(flow.state.value is PlayUpdateState.Required)
        play.answer = none
        flow.check(manual = false)
        assertEquals("installed elsewhere, the screen goes", PlayUpdateState.Idle, flow.state.value)
    }

    @Test fun `UP-14 no answer from Play never blocks and the manual check says it failed`() = runBlocking {
        val flow = flow(FakePlay(null))
        flow.check(manual = false)
        assertEquals(PlayUpdateState.Idle, flow.state.value)
        assertNull(flow.checkError.value)
        flow.check(manual = true)
        assertEquals("Could not check for updates", flow.checkError.value)
        assertFalse(flow.checked.value)
    }

    @Test fun `UP-14 an update already in progress starts again on its own`() = runBlocking {
        val play = FakePlay(available)
        val flow = flow(play)
        flow.check(manual = false)
        flow.update(serverRequired = false) { true }
        flow.onFlowResult(PlayFlowResult.CANCELLED)
        play.answer = available.copy(availability = PlayAvailability.IN_PROGRESS)
        flow.check(manual = false)
        assertEquals(PlayUpdateState.Required(2300, true), flow.state.value)
    }

    @Test fun `UP-14 the listing when Play does not allow an immediate update`() = runBlocking {
        val flow = flow(FakePlay(available.copy(immediateAllowed = false)))
        flow.check(manual = false)
        var started = false
        assertEquals(PlayUpdateRoute.LISTING, flow.update(serverRequired = false) { started = true; true })
        assertFalse(started)
    }

    @Test fun `UP-13 4 the server's 426 runs the immediate update or opens the listing`() = runBlocking {
        assertEquals(PlayUpdateRoute.IMMEDIATE, flow(FakePlay(available)).update(serverRequired = true) { true })
        assertEquals(PlayUpdateRoute.LISTING, flow(FakePlay(none)).update(serverRequired = true) { true })
        assertEquals(PlayUpdateRoute.LISTING, flow(FakePlay(null)).update(serverRequired = true) { true })
        assertEquals(PlayUpdateRoute.NONE, flow(FakePlay(none)).update(serverRequired = false) { true })
    }
}
