package com.piyushdoorwar.ahaarly.ui

import com.piyushdoorwar.ahaarly.core.format.Spoken
import com.piyushdoorwar.ahaarly.ui.components.pickedDateText
import com.piyushdoorwar.ahaarly.ui.components.pickedTimeText
import com.piyushdoorwar.ahaarly.ui.day.CHAT_DELETE_BODY
import com.piyushdoorwar.ahaarly.ui.day.CHAT_HAS_SAVED_ITEMS
import com.piyushdoorwar.ahaarly.ui.day.DISCARDED_LINE
import com.piyushdoorwar.ahaarly.ui.day.DISCARD_UNDO_MS
import java.time.LocalDate
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Black-box acceptance tests for spec/30-app-look.md LK-99..LK-102 (tester, from the spec only). */
class LookRoundLk99Lk102AcceptanceTest {

    private lateinit var saved: Locale

    @Before fun englishLocale() {
        saved = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After fun restoreLocale() = Locale.setDefault(saved)

    // LK-99
    @Test fun `LK-99 a picked date shows the way the phone does`() {
        assertEquals("Wed, 23 Dec 2026", pickedDateText("2026-12-23"))
        assertEquals("Fri, 1 Jan 2027", pickedDateText("2027-01-01"))
        assertEquals("Wed, 23 Dec 2026", Spoken.fieldDay(LocalDate.of(2026, 12, 23)))
    }

    @Test fun `LK-99 the field text and the spoken day agree`() {
        val day = LocalDate.of(2026, 2, 28)
        assertEquals(Spoken.fieldDay(day), pickedDateText(day.toString()))
    }

    @Test fun `LK-99 a time follows the 24-hour setting`() {
        assertEquals("13:05", pickedTimeText("13:05", true, "Now"))
        assertEquals("00:00", pickedTimeText("00:00", true, "Now"))
    }

    @Test fun `LK-99 a time follows the 12-hour setting`() {
        val afternoon = pickedTimeText("13:05", false, "Now")
        assertTrue(afternoon, afternoon.contains("1:05"))
        assertTrue(afternoon, afternoon.lowercase().contains("pm"))
        assertFalse(afternoon, afternoon.contains("13"))
        val midnight = pickedTimeText("00:00", false, "Now")
        assertTrue(midnight, midnight.contains("12:00"))
        assertTrue(midnight, midnight.lowercase().contains("am"))
        val noon = pickedTimeText("12:00", false, "Now")
        assertTrue(noon, noon.contains("12:00"))
        assertTrue(noon, noon.lowercase().contains("pm"))
    }

    @Test fun `LK-99 an empty optional time shows Now or Not set`() {
        assertEquals("Now", pickedTimeText("", false, "Now"))
        assertEquals("Now", pickedTimeText("", true, "Now"))
        assertEquals("Not set", pickedTimeText("", true, "Not set"))
    }

    // LK-101
    @Test fun `LK-101 the discard waits 5 seconds with the Estimate discarded line`() {
        assertEquals(5_000L, DISCARD_UNDO_MS)
        assertEquals("Estimate discarded", DISCARDED_LINE)
    }

    // LK-102
    @Test fun `LK-102 delete chat dialog wording`() {
        assertEquals(
            "This removes its messages and photos from this phone and from your next Drive backup. It can't be undone.",
            CHAT_DELETE_BODY,
        )
        assertEquals(
            "This chat has saved food or drinks, so it stays. Delete them in the Food log first if you want the chat gone.",
            CHAT_HAS_SAVED_ITEMS,
        )
    }
}
