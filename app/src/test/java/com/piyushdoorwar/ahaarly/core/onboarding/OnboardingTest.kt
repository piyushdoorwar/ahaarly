package com.piyushdoorwar.ahaarly.core.onboarding

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingTest {
    private val states get() = OnboardingProgress().stepStates().map { it.second }

    @Test
    fun `ON-03 stepper states are pending, current, done and skipped`() {
        var p = OnboardingProgress()
        assertEquals(listOf(StepState.CURRENT) + List(5) { StepState.PENDING }, p.stepStates().map { it.second })
        p = p.advance(StepMark.DONE).advance(StepMark.DONE).advance(StepMark.SKIPPED)
        assertEquals(listOf(StepState.DONE, StepState.DONE, StepState.SKIPPED, StepState.CURRENT,
            StepState.PENDING, StepState.PENDING), p.stepStates().map { it.second })
        assertEquals("Step 4 of 6, Backup", p.announcement())
    }

    @Test
    fun `ON-04 Agree needs the scroll to the end and then the tick`() {
        val start = TermsGate()
        assertFalse(start.checkEnabled)
        assertFalse(start.agreeEnabled)
        assertEquals("Scroll to the end of the Terms first.", start.reason)
        val read = start.copy(read = true)
        assertTrue(read.checkEnabled)
        assertFalse(read.agreeEnabled)
        assertEquals("Tick the box to continue.", read.reason)
        assertTrue(read.copy(checked = true).agreeEnabled)
        assertFalse(read.copy(checked = true, pending = true).agreeEnabled)
        assertEquals("Retry", read.copy(checked = true, error = "x").label)
    }

    @Test
    fun `ON-06 rows ask health connect then camera then microphone and Allow all asks only what is new`() {
        val p = OnboardingProgress()
        assertEquals(listOf(OnboardingPermission.HEALTH_CONNECT, OnboardingPermission.CAMERA, OnboardingPermission.MICROPHONE),
            p.permissionQueue(true))
        assertEquals("Allow all", p.permissionAction(true).label)
        val asked = p.withResult(OnboardingPermission.HEALTH_CONNECT, PermissionResult.ALLOWED)
            .withResult(OnboardingPermission.CAMERA, PermissionResult.DENIED)
            .withResult(OnboardingPermission.MICROPHONE, PermissionResult.ALLOWED)
        assertEquals("Continue", asked.permissionAction(true).label)
        assertEquals(PermissionStatus.DENIED, asked.permissionRows(true)[1].status)
        assertEquals("Skipped", asked.permissionRows(true)[1].label)
        assertTrue(asked.anyPermissionAllowed())
    }

    @Test
    fun `ON-09 an unavailable Health Connect is not asked`() {
        val p = OnboardingProgress()
        assertEquals("Not available", p.permissionRows(false)[0].label)
        assertEquals(listOf(OnboardingPermission.CAMERA, OnboardingPermission.MICROPHONE), p.permissionQueue(false))
    }

    @Test
    fun `ON-10 Back never reaches Terms and Welcome has none and there is no skip all`() {
        var p = OnboardingProgress()
        assertFalse(p.canGoBack())
        p = p.advance(StepMark.DONE)
        assertEquals(OnboardingStep.WELCOME, p.step)
        assertFalse(p.canGoBack())
        p = p.advance(StepMark.DONE).advance(StepMark.SKIPPED)
        assertEquals(OnboardingStep.BACKUP, p.step)
        assertTrue(p.canGoBack())
        assertEquals(OnboardingStep.PERMISSIONS, p.goBack().step)
        assertEquals(StepMark.SKIPPED, p.goBack().marks[OnboardingStep.PERMISSIONS])
        assertTrue(OnboardingProgress::class.java.methods.none { it.name.contains("skipAll", ignoreCase = true) })
    }

    @Test
    fun `ON-13 an existing install starts after Terms with satisfied items done`() {
        val p = OnboardingProgress().startingAfterTerms().preSatisfy(SatisfiedFacts(
            granted = OnboardingPermission.entries.toSet(), driveConnected = true))
        assertEquals(OnboardingStep.WELCOME, p.step)
        assertEquals(StepMark.DONE, p.marks[OnboardingStep.TERMS])
        assertEquals("Continue", p.permissionAction(true).label)
        assertEquals(BackupResult.ON, p.backup)
    }

    @Test
    fun `ON-01 progress round-trips as JSON with no account or secret fields`() {
        val p = OnboardingProgress().advance(StepMark.DONE)
            .withResult(OnboardingPermission.CAMERA, PermissionResult.DENIED).copy(backup = BackupResult.RESTORED)
        val raw = Json.encodeToString(OnboardingProgress.serializer(), p)
        assertEquals(p, Json.decodeFromString(OnboardingProgress.serializer(), raw))
        assertFalse(raw.contains("token", ignoreCase = true))
        assertFalse(raw.contains("email", ignoreCase = true))
    }

    @Test
    fun `ON-06 the done summary reflects what is on`() {
        val p = OnboardingProgress().withResult(OnboardingPermission.CAMERA, PermissionResult.ALLOWED)
            .copy(backup = BackupResult.ON, creditsRedeemed = true)
        val lines = p.doneSummary(true)
        assertEquals("1 of 3 allowed", lines[0].text)
        assertTrue(lines.all { it.on })
        assertFalse(OnboardingProgress().doneSummary(true).any { it.on })
    }

    @Test
    fun `BL-11 ON-08 the Credits step line after a grant and after a redeem, the later one deciding`() {
        assertEquals(null, OnboardingProgress().creditsAddedLine)
        val bought = OnboardingProgress().creditsAdded(byPurchase = true)
        assertTrue(bought.creditsRedeemed)
        assertEquals("Credits added.", bought.creditsAddedLine)
        val redeemed = OnboardingProgress().creditsAdded(byPurchase = false)
        assertEquals("Voucher redeemed. Credits added.", redeemed.creditsAddedLine)
        assertEquals("Voucher redeemed. Credits added.", bought.creditsAdded(byPurchase = false).creditsAddedLine)
        assertEquals("Credits added.", redeemed.creditsAdded(byPurchase = true).creditsAddedLine)
        val raw = Json.encodeToString(OnboardingProgress.serializer(), bought)
        assertEquals(bought, Json.decodeFromString(OnboardingProgress.serializer(), raw))
    }

    @Test
    fun `ON-12 no onboarding copy mentions telemetry or diagnostics`() {
        val copy = OnboardingPermission.entries.joinToString(" ") { it.title + it.reason } +
            OnboardingProgress.CREDITS_UNAVAILABLE + OnboardingProgress().doneSummary(true).joinToString { it.label + it.text }
        assertFalse(copy.contains("telemetry", ignoreCase = true))
        assertFalse(copy.contains("diagnostic", ignoreCase = true))
        assertEquals(6, states.size)
    }

    @Test
    fun `ON-14 the system state wins over the local record`() {
        val p = OnboardingProgress()
            .withResult(OnboardingPermission.CAMERA, PermissionResult.ALLOWED)
            .answered(OnboardingPermission.MICROPHONE, granted = false)
            .withSystemState(SatisfiedFacts(granted = setOf(OnboardingPermission.MICROPHONE),
                revoked = setOf(OnboardingPermission.CAMERA)))
        assertEquals(PermissionResult.NOT_ASKED, p.result(OnboardingPermission.CAMERA))
        assertEquals(PermissionResult.ALLOWED, p.result(OnboardingPermission.MICROPHONE))
    }

    @Test
    fun `ON-14 a row Android will not ask again is blocked until the system grants it`() {
        fun blocked(p: OnboardingProgress) = p.permissionRows(true).first { it.permission == OnboardingPermission.CAMERA }.blocked
        val once = OnboardingProgress().answered(OnboardingPermission.CAMERA, granted = false, rationaleAfter = true)
        assertFalse(blocked(once))
        val twice = once.answered(OnboardingPermission.CAMERA, granted = false, rationaleBefore = true)
        assertTrue(blocked(twice))
        assertFalse(blocked(twice.withSystemState(SatisfiedFacts(granted = setOf(OnboardingPermission.CAMERA)))))
        // A first dismissal is not permanent.
        assertFalse(blocked(OnboardingProgress().answered(OnboardingPermission.CAMERA, granted = false)))
    }

    @Test
    fun `ON-14 Run setup again replays steps 2 to 6 with current states and never Terms`() {
        val done = OnboardingProgress(step = OnboardingStep.DONE, backup = BackupResult.RESTORED, creditsRedeemed = true)
            .withResult(OnboardingPermission.CAMERA, PermissionResult.ALLOWED).finish()
        val again = done.runAgain(SatisfiedFacts(revoked = setOf(OnboardingPermission.CAMERA)))
        assertEquals(OnboardingStep.WELCOME, again.step)
        assertFalse(again.finished)
        assertTrue(again.rerun)
        assertEquals(StepState.DONE, again.stepStates().first().second)
        assertEquals(List(4) { StepState.PENDING }, again.stepStates().drop(2).map { it.second })
        assertFalse(again.canGoBack())
        assertEquals(BackupResult.NOT_ASKED, again.backup)
        assertEquals(PermissionResult.NOT_ASKED, again.result(OnboardingPermission.CAMERA))
        assertFalse(again.creditsRedeemed)
        assertEquals(BackupResult.ON, done.runAgain(SatisfiedFacts(driveConnected = true)).backup)
    }

    @Test
    fun `ON-14 Done does not say none yet to an account with credits`() {
        val line = OnboardingProgress(creditsAvailable = true).doneSummary(true).last()
        assertTrue(line.on)
        assertEquals("You have credits.", line.text)
    }

    @Test
    fun `ON-14 a Settings or replayed grant turns on only what is new`() {
        val asked = setOf("nutrition", "steps")
        val settings = OnboardingProgress().finish()
        assertEquals(asked, settings.healthGrantsToTurnOn(asked, before = emptySet()))
        // A switch turned off while its permission stayed granted is not newly granted.
        assertEquals(setOf("steps"), settings.healthGrantsToTurnOn(asked, before = setOf("nutrition")))
        assertEquals(emptySet<String>(), settings.healthGrantsToTurnOn(asked, before = null))
        assertEquals(setOf("steps"), OnboardingProgress(rerun = true).healthGrantsToTurnOn(asked, setOf("nutrition")))
        assertEquals(asked, OnboardingProgress().healthGrantsToTurnOn(asked, setOf("nutrition")))
    }
}
