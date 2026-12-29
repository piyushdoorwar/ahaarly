package com.piyushdoorwar.ahaarly.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class KeptPhotosTest {
    @Test fun `ST-28 the row says how many and how much`() {
        assertEquals("120 photos, 48 MB", keptPhotosLine(KeptPhotos(120, 48_200_000, 3)))
        assertEquals("1 photo, less than 1 MB", keptPhotosLine(KeptPhotos(1, 400_000, 0)))
        assertEquals("1,200 photos, 1,024 MB", keptPhotosLine(KeptPhotos(1_200, 1_024_000_000, 0)))
        assertEquals("No photos", keptPhotosLine(KeptPhotos(0, 0, 0)))
    }
}
