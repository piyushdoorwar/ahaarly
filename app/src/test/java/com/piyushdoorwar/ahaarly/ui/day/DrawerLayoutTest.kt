package com.piyushdoorwar.ahaarly.ui.day

import org.junit.Assert.*
import org.junit.Test

class DrawerLayoutTest {
    @Test fun MN_01_calendar_digit_bounds_center_below_top_bar_with_clearance() {
        for (density in listOf(1f, 1.5f, 2f, 3f, 4f)) {
            val size = 32f * density
            val gap = 2f * density
            val interior = calendarInterior(size, gap)
            assertEquals(size * 600f / 960f, interior.centerY, .001f)
            for (width in listOf(8f, 17f)) {
                val inkWidth = width * density
                val inkHeight = 12f * density
                val scale = interior.fitScale(inkWidth, inkHeight)
                assertTrue(interior.centerY - inkHeight * scale / 2 >= size * 400f / 960f + gap - .001f)
                assertTrue(interior.centerY + inkHeight * scale / 2 <= size * 800f / 960f - gap + .001f)
                assertTrue(inkWidth * scale <= interior.right - interior.left + .001f)
            }
        }
    }

    @Test fun MN_02_search_requires_explicit_activation_in_each_open_session() {
        assertFalse(DrawerSearchSession(false).activate().editing)
        val opened = DrawerSearchSession(true)
        assertFalse(opened.editing)
        assertTrue(opened.activate().editing)
        assertFalse(DrawerSearchSession(false).editing)
        assertFalse(DrawerSearchSession(true).editing)
    }
}
