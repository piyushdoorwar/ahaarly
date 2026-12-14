package com.piyushdoorwar.ahaarly.ui.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignInArtworkTest {
    @Test fun `artwork cycle is bounded seamless and staggered`() {
        assertEquals(8000, SignInLoopMillis)
        for (offset in listOf(0f, .325f, .65f)) {
            assertEquals(artworkWave(0f, offset), artworkWave(1f, offset), .00001f)
            for (step in 0..100) assertTrue(artworkWave(step / 100f, offset) in 0f..1f)
        }
        assertEquals(0f, artworkWave(0f), .00001f)
        assertEquals(1f, artworkWave(.5f), .00001f)
        assertTrue(artworkWave(0f, .325f) > artworkWave(0f))
    }
}
