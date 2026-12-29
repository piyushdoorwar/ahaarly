package com.piyushdoorwar.ahaarly.ui.components

import android.app.Activity
import android.app.Application
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class CoveredTapCallbackTest {
    private val reached = mutableListOf<Int>()
    private val seen = mutableListOf<Boolean>()
    private val activity = object : Activity() {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean { reached += event.actionMasked; return true }
    }
    private val callback = CoveredTapCallback(activity) { seen += it }

    private fun send(action: Int, flags: Int = 0) {
        val event = MotionEvent.obtain(0L, 0L, action, 1, arrayOf(MotionEvent.PointerProperties().apply { id = 0 }),
            arrayOf(MotionEvent.PointerCoords().apply { x = 1f; y = 1f; pressure = 1f; size = 1f }), 0, 0, 1f, 1f, 0, 0, 0, flags)
        assertTrue(callback.dispatchTouchEvent(event))
        event.recycle()
    }

    @Test fun `SEC-16 a tap through another app's window never reaches the screen, and is reported`() {
        send(MotionEvent.ACTION_DOWN, MotionEvent.FLAG_WINDOW_IS_OBSCURED)
        send(MotionEvent.ACTION_UP, MotionEvent.FLAG_WINDOW_IS_OBSCURED)
        assertEquals(emptyList<Int>(), reached)
        assertEquals(listOf(true), seen)
        send(MotionEvent.ACTION_DOWN); send(MotionEvent.ACTION_UP)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), reached)
        assertEquals(listOf(true, false), seen)
    }

    @Test fun `SEC-16 a cover that arrives mid-tap cancels the press`() {
        send(MotionEvent.ACTION_DOWN)
        send(MotionEvent.ACTION_UP, MotionEvent.FLAG_WINDOW_IS_OBSCURED)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), reached)
    }

    @Test fun `SEC-16 every screen that can't be undone has the guard`() {
        val ui = java.io.File("src/main/java/com/piyushdoorwar/ahaarly/ui")
        for ((file, inside) in mapOf("onboarding/OnboardingScreen.kt" to 1, "auth/AnimatedSignInContent.kt" to 1, "settings/SettingsScreen.kt" to 1,
            "settings/BackupScreen.kt" to 2, "settings/DatabaseRecoveryScreen.kt" to 1, "settings/BuyCreditsScreen.kt" to 1,
            "settings/VoucherRedemptionScreen.kt" to 1, "settings/EraseDataScreen.kt" to 1)) {
            val source = ui.resolve(file).readText()
            assertEquals(file, inside, Regex("CoveredTapNotice\\(\\)|rememberCoveredTapGuard\\(\\)").findAll(source).count())
        }
    }

    @Test fun `SEC-16 a guard that left the screen passes everything on`() {
        callback.active = false
        send(MotionEvent.ACTION_DOWN, MotionEvent.FLAG_WINDOW_IS_OBSCURED)
        assertEquals(listOf(MotionEvent.ACTION_DOWN), reached)
    }
}
