package com.piyushdoorwar.ahaarly.core.text

import com.piyushdoorwar.ahaarly.core.text.TextLimit.Change
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextLimitTest {
    @Test fun `QR-07 typing stops at the limit and a paste is cut with a word about it`() {
        assertEquals(Change("abcde"), TextLimit.change("abcd", "abcde", 5))
        assertEquals("typing on is quietly refused", Change("abcde"), TextLimit.change("abcde", "abcdef", 5))
        assertEquals(Change("abcde", shortened = true), TextLimit.change("ab", "abcdefgh", 5))
        assertEquals(Change("abcde", shortened = true), TextLimit.change("", "abcdef", 5))
        assertEquals("a full field refuses a paste", Change("abcde", shortened = true), TextLimit.change("abcde", "abcdeXYZ", 5))
    }

    @Test fun `QR-07 an older longer value stays whole and may only get shorter`() {
        val old = "x".repeat(200)
        assertEquals(Change(old), TextLimit.change(old, old, 120))
        assertEquals(old, TextLimit.change(old, old + "y", 120).text)
        assertEquals("x".repeat(199), TextLimit.change(old, "x".repeat(199), 120).text)
    }

    @Test fun `QR-07 an emoji or a joined Indian letter is never cut in half`() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        for (limit in 3..(2 + family.length)) assertEquals("limit $limit", if (limit == 2 + family.length) "ab$family" else "ab", TextLimit.cut("ab$family", limit).also { if (limit < 2 + family.length) assertTrue(it == "ab") })
        val ksha = "\u0915\u094D\u0937" // one joined letter
        assertEquals("a", TextLimit.cut("a$ksha", 2))
        assertEquals("a", TextLimit.cut("a$ksha", 3))
        assertEquals("a$ksha", TextLimit.cut("a$ksha", 4))
    }

    @Test fun `QR-07 names keep any script and lose line breaks and invisible characters`() {
        assertEquals("Crème brûlée", TextLimit.change("", "Crème\nbrûlée", 80).text)
        assertEquals("two\nlines", TextLimit.change("", "two\nlines", 80, lines = true).text)
        assertEquals("पनीर टिक्का", TextLimit.change("", "\u200Bपनीर\u202E टिक्का\u0007", 80).text)
    }

    @Test fun `QR-07 the counter shows for the last tenth only, and names and amounts have bounds`() {
        assertEquals(null, TextLimit.counter(3_599, 4_000))
        assertEquals("3,600 of 4,000", TextLimit.counter(3_600, 4_000))
        assertEquals(10, TextLimit.aliases((1..14).map { "name $it" }).size)
        assertTrue(TextLimit.validFoodAmount(100_000.0))
        assertFalse(TextLimit.validFoodAmount(100_000.1))
        assertFalse(TextLimit.validFoodAmount(0.0))
    }
}
