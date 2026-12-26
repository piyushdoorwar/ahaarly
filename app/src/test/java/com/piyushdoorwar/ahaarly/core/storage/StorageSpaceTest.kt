package com.piyushdoorwar.ahaarly.core.storage

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class StorageSpaceTest {
    @Test fun `QR-02 needs twice the expected size and 50 MB`() {
        assertEquals(120_000_000L, StorageSpace.needed(35_000_000))
        assertEquals(50_000_000L, StorageSpace.needed(-1))
        StorageSpace.require(File("."), 35_000_000, usable = 120_000_000)
        val error = assertThrows(NotEnoughSpace::class.java) { StorageSpace.require(File("."), 35_000_000, usable = 119_999_999) }
        assertEquals("Not enough free space. Ahaarly needs about 120 MB. Free some space, then try again.", error.message)
    }

    @Test fun `QR-02 a full disk is named, any other failure keeps its own words`() {
        val full = IllegalStateException("wrapped", IOException("write failed: ENOSPC (No space left on device)"))
        assertEquals("Couldn't save. Your phone is full.", StorageSpace.saveFailure(full, "Try again."))
        assertEquals("Couldn't save the photo. Your phone is almost full.", StorageSpace.saveFailure(PhotoStorageFull(full), "Try again."))
        assertEquals("Try again.", StorageSpace.saveFailure(IOException("timeout"), "Try again."))
        assertEquals("Try again.", StorageSpace.saveFailure(null, "Try again."))
    }
}
