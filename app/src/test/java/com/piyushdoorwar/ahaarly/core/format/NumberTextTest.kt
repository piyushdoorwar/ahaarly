package com.piyushdoorwar.ahaarly.core.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NumberTextTest {
    @Test fun `DH-52 UC-31 a decimal comma, a decimal point and Indian digits are the same amount`() {
        listOf("0,5", "0.5", "०.५", "०,५", " 0.5 ", ".5", "௦.௫").forEach { assertEquals(it, 0.5, NumberText.read(it)!!, 0.0) }
        listOf("250,5", "250.5", "२५०.५").forEach { assertEquals(it, 250.5, NumberText.read(it)!!, 0.0) }
        assertEquals(0.0, NumberText.read("0")!!, 0.0)
        assertEquals(12.0, NumberText.read("12.")!!, 0.0)
        assertEquals(100000.0, NumberText.read("100000")!!, 0.0)
    }

    @Test fun `UC-31 two separators, signs, exponents and letters are refused`() {
        listOf("1,234.5", "1.234,5", "1.2.3", "1,2,3", "-2", "+2", "1e5", "5f", "0x1F", "NaN", "Infinity", "2 5", "250 ml", ".", ",", "", "  ")
            .forEach { assertNull(it, NumberText.read(it)) }
    }

    @Test fun `UC-31 a target is a whole number in any of the digits`() {
        listOf("2000", " 2000 ", "२०००", "2000.0").forEach { assertEquals(it, 2000, NumberText.whole(it)) }
        listOf("2000.5", "2,000,0", "10,000", "2,000", "1.000", "१०,०००", "-1", "99999999999", "").forEach { assertNull(it, NumberText.whole(it)) }
    }
}
