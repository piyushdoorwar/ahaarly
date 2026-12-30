package com.piyushdoorwar.ahaarly.core.dashboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Black-box acceptance tests for 48 DX-41 and 17 DH-31, written from the spec. */
class ReminderChimeAcceptanceTest {
    // Android's NotificationManager importance levels.
    private val none = 0
    private val min = 1
    private val low = 2
    private val default = 3

    @Test
    fun `DH-31 the channel has default importance`() {
        assertEquals(default, ReminderChannelPolicy.DEFAULT_IMPORTANCE)
    }

    @Test
    fun `DX-41 first install gets default importance and the chime`() {
        for (hadSound in listOf(true, false)) {
            val setup = ReminderChannelPolicy.carryOver(null, hadSound)
            assertEquals(default, setup.importance)
            assertTrue(setup.chime)
        }
    }

    @Test
    fun `DX-41 an untouched old channel gets the chime`() {
        val setup = ReminderChannelPolicy.carryOver(default, true)
        assertEquals(default, setup.importance)
        assertTrue(setup.chime)
    }

    @Test
    fun `DX-41 a blocked or lowered old channel keeps its importance`() {
        for (importance in listOf(none, min, low)) {
            for (hadSound in listOf(true, false)) {
                assertEquals(importance, ReminderChannelPolicy.carryOver(importance, hadSound).importance)
            }
        }
    }

    @Test
    fun `DX-41 a silenced old channel stays silent`() {
        for (importance in listOf(none, min, low, default)) {
            val setup = ReminderChannelPolicy.carryOver(importance, false)
            assertEquals(importance, setup.importance)
            assertFalse("importance $importance", setup.chime)
        }
    }

    @Test
    fun `DX-41 the chime is under 1_5 seconds`() {
        val seconds = mp3Seconds(File("src/main/res/raw/water_chime.mp3").readBytes())
        assertTrue("chime is $seconds s", seconds > 0.1 && seconds < 1.5)
    }

    /** Sums MPEG Layer III frame durations, skipping a leading ID3v2 tag. */
    private fun mp3Seconds(bytes: ByteArray): Double {
        fun u(i: Int) = bytes[i].toInt() and 0xff
        var i = 0
        if (bytes.size > 10 && String(bytes, 0, 3) == "ID3") {
            i = 10 + ((u(6) shl 21) or (u(7) shl 14) or (u(8) shl 7) or u(9))
        }
        var seconds = 0.0
        while (i + 4 <= bytes.size) {
            val version = (u(i + 1) shr 3) and 3
            val layer = (u(i + 1) shr 1) and 3
            val bitrateIndex = u(i + 2) shr 4
            val rateIndex = (u(i + 2) shr 2) and 3
            if (u(i) != 0xff || (u(i + 1) and 0xe0) != 0xe0 || version == 1 || layer != 1 ||
                bitrateIndex !in 1..14 || rateIndex == 3
            ) {
                i++
                continue
            }
            val mpeg1 = version == 3
            val kbps = if (mpeg1) {
                intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)[bitrateIndex]
            } else {
                intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)[bitrateIndex]
            }
            val rate = intArrayOf(44100, 48000, 32000)[rateIndex] /
                when (version) { 3 -> 1; 2 -> 2; else -> 4 }
            val samples = if (mpeg1) 1152 else 576
            seconds += samples.toDouble() / rate
            i += samples / 8 * kbps * 1000 / rate + ((u(i + 2) shr 1) and 1)
        }
        return seconds
    }
}
