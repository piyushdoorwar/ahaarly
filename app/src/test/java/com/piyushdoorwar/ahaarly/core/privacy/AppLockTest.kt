package com.piyushdoorwar.ahaarly.core.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    private var time = 0L
    private val lock = AppLock { time }
    private fun away(millis: Long) { lock.hidden(); time += millis; lock.shown() }
    private fun unlock() { assertTrue(lock.ask()); lock.answered(true) }

    @Test fun `SEC-13 nothing is shown before the setting is read, and a cold start is locked`() {
        lock.shown()
        assertNull(lock.locked)
        lock.setting(true, LockAfter.ONE_MINUTE)
        assertEquals(true, lock.locked)
        unlock()
        assertEquals(false, lock.locked)
    }

    @Test fun `SEC-13 off never locks, and turning it on in Settings locks only later`() {
        lock.shown()
        lock.setting(false, LockAfter.ONE_MINUTE)
        away(600_000)
        assertEquals(false, lock.locked)
        lock.setting(true, LockAfter.ONE_MINUTE)
        assertEquals(false, lock.locked)
        away(60_000)
        assertEquals(true, lock.locked)
    }

    @Test fun `SEC-13 each choice asks after its own time in the background`() {
        LockAfter.entries.forEach { choice ->
            val lock = AppLock { time }
            lock.shown(); lock.setting(true, choice); lock.ask(); lock.answered(true)
            if (choice.millis > 0) {
                lock.hidden(); time += choice.millis - 1; assertFalse(lock.locksWhenShown()); lock.shown()
                assertEquals("$choice too early", false, lock.locked)
            }
            lock.hidden(); time += choice.millis; assertTrue(lock.locksWhenShown()); lock.shown()
            assertEquals("$choice", true, lock.locked)
        }
    }

    @Test fun `SEC-13 the prompt's own trip to the background does not lock again`() {
        lock.shown()
        lock.setting(true, LockAfter.IMMEDIATELY)
        assertTrue(lock.ask())
        assertFalse("one prompt at a time", lock.ask())
        lock.hidden(); time += 5_000
        lock.answered(true) // the screen lock page can answer before this app is back
        lock.shown()
        assertEquals(false, lock.locked)
        assertTrue(lock.ask())
        lock.hidden(); time += 5_000; lock.shown()
        lock.answered(true) // or after it
        assertEquals(false, lock.locked)
    }

    @Test fun `SEC-13 leaving while a prompt is up counts as leaving`() {
        lock.shown()
        lock.setting(true, LockAfter.IMMEDIATELY)
        unlock()
        lock.ask() // for example to turn the lock off
        lock.hidden(); time += 1_000; lock.shown()
        lock.answered(false)
        assertEquals(true, lock.locked)
    }

    @Test fun `SEC-13 a cancelled prompt stays locked, and closing the app locks it`() {
        lock.shown()
        lock.setting(true, LockAfter.FIVE_MINUTES)
        lock.ask(); lock.answered(false)
        assertEquals(true, lock.locked)
        unlock()
        lock.hidden(); lock.closed(); lock.shown()
        assertEquals(true, lock.locked)
    }

    @Test fun `SEC-13 an unknown stored time is one minute`() = assertEquals(LockAfter.ONE_MINUTE, LockAfter.of("later"))
}
