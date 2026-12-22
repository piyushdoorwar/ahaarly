package com.piyushdoorwar.ahaarly.core.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tester's black-box acceptance for spec 39, Run setup again (ON-14) with ON-06, ON-09, ON-10
 * and ON-11, written from the spec and the public signatures of the onboarding core.
 */
class OnboardingSetupOn14AcceptanceTest {
    private val health = OnboardingPermission.HEALTH_CONNECT
    private val camera = OnboardingPermission.CAMERA
    private val microphone = OnboardingPermission.MICROPHONE
    private val everything = OnboardingPermission.entries.toSet()

    private fun finished(
        permissions: PermissionResult? = null,
        mark: StepMark = StepMark.SKIPPED,
        backup: BackupResult = BackupResult.NOT_ASKED,
        redeemed: Boolean = false,
    ) = OnboardingProgress(
        step = OnboardingStep.DONE,
        marks = OnboardingStep.entries.associateWith { StepMark.DONE } + mapOf(
            OnboardingStep.PERMISSIONS to mark, OnboardingStep.BACKUP to mark, OnboardingStep.CREDITS to mark,
        ),
        permissions = permissions?.let { result -> OnboardingPermission.entries.associateWith { result } } ?: emptyMap(),
        backup = backup,
        creditsRedeemed = redeemed,
        finished = true,
    )

    private fun OnboardingProgress.state(step: OnboardingStep) = stepStates().first { it.first == step }.second
    private fun OnboardingProgress.status(permission: OnboardingPermission, healthAvailable: Boolean = true) =
        permissionRows(healthAvailable).first { it.permission == permission }.status

    @Test
    fun `ON-14 run again starts at Welcome with Terms done and no Back`() {
        val again = finished().runAgain(SatisfiedFacts())
        assertEquals(OnboardingStep.WELCOME, again.step)
        assertEquals(StepState.DONE, again.state(OnboardingStep.TERMS))
        assertTrue(again.rerun)
        assertFalse(again.finished)
        assertFalse(again.canGoBack())
        assertEquals(OnboardingStep.WELCOME, again.goBack().step)
    }

    @Test
    fun `ON-14 run again shows granted permissions and connected Drive as done`() {
        val again = finished().runAgain(SatisfiedFacts(granted = everything, driveConnected = true))
        OnboardingPermission.entries.forEach { assertEquals(PermissionStatus.ALLOWED, again.status(it)) }
        assertEquals(emptyList<OnboardingPermission>(), again.permissionQueue(true))
        // Spec gap: whether a satisfied step ahead of the current one is ticked at once.
        assertFalse(again.state(OnboardingStep.PERMISSIONS) == StepState.SKIPPED)
        assertFalse(again.state(OnboardingStep.BACKUP) == StepState.SKIPPED)
        val lines = again.doneSummary(true)
        assertTrue(lines.first { it.label == "Permissions" }.on)
        assertTrue(lines.first { it.label == "Google Drive backup" }.on)
    }

    @Test
    fun `ON-14 ON-11 run again does not show a revoked permission as allowed or done`() {
        val before = finished(PermissionResult.ALLOWED, StepMark.DONE)
        val again = before.runAgain(SatisfiedFacts(revoked = everything))
        OnboardingPermission.entries.forEach { assertFalse(again.status(it) == PermissionStatus.ALLOWED) }
        assertEquals(OnboardingPermission.entries.toList(), again.permissionQueue(true))
        assertFalse(again.state(OnboardingStep.PERMISSIONS) == StepState.DONE)
    }

    @Test
    fun `ON-14 run again does not show Drive as on after it was disconnected`() {
        val again = finished(mark = StepMark.DONE, backup = BackupResult.ON).runAgain(SatisfiedFacts(driveConnected = false))
        assertFalse(again.state(OnboardingStep.BACKUP) == StepState.DONE)
        assertFalse(again.doneSummary(true).first { it.label == "Google Drive backup" }.on)
    }

    @Test
    fun `ON-14 run again alone allows nothing the user has not tapped`() {
        val again = finished().runAgain(SatisfiedFacts())
        assertFalse(again.anyPermissionAllowed())
        assertEquals(BackupResult.NOT_ASKED, again.backup)
        assertFalse(again.creditsRedeemed)
    }

    @Test
    fun `ON-11 a system grant clears a blocked hint on run again`() {
        val blocked = finished()
            .answered(camera, granted = false, rationaleBefore = false, rationaleAfter = true)
            .answered(camera, granted = false, rationaleBefore = true, rationaleAfter = false)
        assertTrue(blocked.permissionRows(true).first { it.permission == camera }.blocked)
        val again = blocked.runAgain(SatisfiedFacts(granted = setOf(camera)))
        assertEquals(PermissionStatus.ALLOWED, again.status(camera))
        assertFalse(again.permissionRows(true).first { it.permission == camera }.blocked)
    }

    @Test
    fun `ON-11 one refusal is not blocked and two are`() {
        val once = finished().answered(microphone, granted = false, rationaleBefore = false, rationaleAfter = true)
        assertFalse(once.permissionRows(true).first { it.permission == microphone }.blocked)
        assertEquals(PermissionStatus.DENIED, once.status(microphone))
        val twice = once.answered(microphone, granted = false, rationaleBefore = true, rationaleAfter = false)
        assertTrue(twice.permissionRows(true).first { it.permission == microphone }.blocked)
        assertFalse("a blocked permission gets no dialog", microphone in twice.permissionQueue(true))
    }

    @Test
    fun `ON-06 requests run Health Connect, camera, microphone and a grant affects only its row`() {
        val fresh = OnboardingProgress(step = OnboardingStep.PERMISSIONS)
        assertEquals(listOf(health, camera, microphone), fresh.permissionQueue(true))
        val one = fresh.answered(camera, granted = true)
        assertEquals(PermissionStatus.ALLOWED, one.status(camera))
        assertEquals(PermissionStatus.NOT_ASKED, one.status(health))
        assertEquals(PermissionStatus.NOT_ASKED, one.status(microphone))
        assertEquals(listOf(health, microphone), one.permissionQueue(true))
    }

    @Test
    fun `ON-09 without Health Connect the row says so and only the other two are asked`() {
        val again = finished().runAgain(SatisfiedFacts())
        assertEquals(PermissionStatus.UNAVAILABLE, again.status(health, healthAvailable = false))
        assertEquals(listOf(camera, microphone), again.permissionQueue(false))
    }

    @Test
    fun `ON-10 Back during a replay keeps the results`() {
        val at = finished().runAgain(SatisfiedFacts()).advance(StepMark.DONE)
            .answered(camera, granted = true)
        assertEquals(OnboardingStep.PERMISSIONS, at.step)
        val back = at.goBack()
        assertEquals(OnboardingStep.WELCOME, back.step)
        assertEquals(PermissionStatus.ALLOWED, back.status(camera))
    }
}
