package com.piyushdoorwar.ahaarly.ui.components

import com.piyushdoorwar.ahaarly.ui.day.creditsSweeps
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentMotionTest {
    @Test fun `LK-80 a refused code shakes 3 cycles of at most 4dp and ends where it started`() {
        assertEquals(0f, shakeOffset(0f), 0.0001f)
        assertEquals(0f, shakeOffset(1f), 0.0001f)
        val samples = (0..300).map { shakeOffset(it / 300f) }
        assertTrue(samples.all { abs(it) <= 4f })
        val crossings = samples.zipWithNext().count { (a, b) -> a > 0f && b <= 0f }
        assertEquals(3, crossings)
    }

    @Test fun `LK-80 the ring sweeps only when credits rise`() {
        assertTrue(creditsSweeps(20f, 80f, motion = true))
        assertFalse("a drop as credits are used", creditsSweeps(80f, 79f, motion = true))
        assertFalse("the first value", creditsSweeps(null, 80f, motion = true))
        assertFalse("system animations off", creditsSweeps(20f, 80f, motion = false))
    }

    @Test fun `LK-80 LK-82 the celebration is drawn, plays once per phone, and the voucher page uses it`() {
        assertEquals(12, celebrationDots().size)
        fun read(path: String) = listOf(File(path), File("app", path)).first(File::exists).readText()
        val voucher = read("src/main/java/com/piyushdoorwar/ahaarly/ui/settings/VoucherRedemptionScreen.kt")
        assertTrue(voucher.contains("celebrate = moments.claim(\"first_voucher_redemption\")"))
        assertTrue(voucher.contains(".shakeOn(redemptionError)"))
        assertTrue(voucher.contains("LaunchedEffect(redemptionError) { if (redemptionError != null) haptics.reject() }"))
        val gradle = read("build.gradle.kts")
        assertFalse("no Lottie dependency: the celebration is drawn in Compose", gradle.contains("lottie"))
    }

    @Test fun `LK-63 the end of setup plays the haptic and the celebration once on this phone`() {
        val path = "src/main/java/com/piyushdoorwar/ahaarly/ui/onboarding/OnboardingScreen.kt"
        val source = listOf(File(path), File("app", path)).first(File::exists).readText()
        assertTrue(source.contains("celebrate = moments.claim(\"end_of_setup\")"))
        assertTrue(source.contains("if (celebrate) haptics.confirm()"))
        assertTrue(source.contains("Celebration(celebrate,"))
    }
}
