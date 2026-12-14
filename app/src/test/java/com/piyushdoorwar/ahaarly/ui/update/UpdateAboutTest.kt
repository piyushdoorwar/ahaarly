package com.piyushdoorwar.ahaarly.ui.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateAboutTest {
    private val saved = UpdateAbout(version = "1.0.0", automatic = true)

    @Test fun `LK-31 the switch keeps the saved value while the write runs`() {
        val saving = saved.startAutomatic(false)!!
        assertTrue(saving.savingAutomatic)
        assertTrue(saving.automatic)
        assertNull(saving.automaticError)
    }

    @Test fun `LK-31 a second change cannot start while a save runs or when nothing changes`() {
        assertNull(saved.startAutomatic(false)!!.startAutomatic(true))
        assertNull(saved.startAutomatic(true))
    }

    @Test fun `LK-31 an acknowledged save becomes the switch value`() {
        val done = saved.startAutomatic(false)!!.finishAutomatic(false, saved = true)
        assertFalse(done.automatic)
        assertFalse(done.savingAutomatic)
        assertNull(done.automaticError)
    }

    @Test fun `LK-31 a failed save keeps the last saved value and says so`() {
        val failed = saved.startAutomatic(false)!!.finishAutomatic(false, saved = false)
        assertTrue(failed.automatic)
        assertFalse(failed.savingAutomatic)
        assertEquals(UpdateAbout.AUTOMATIC_SAVE_FAILED, failed.automaticError)
    }

    @Test fun `LK-31 trying again clears the earlier error`() {
        val failed = saved.startAutomatic(false)!!.finishAutomatic(false, saved = false)
        assertNull(failed.startAutomatic(false)!!.automaticError)
    }
}
