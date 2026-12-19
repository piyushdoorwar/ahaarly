package com.piyushdoorwar.ahaarly.core.look

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MealPhotoTest {
    private val turns = listOf(
        MealPhoto.Turn("user", listOf("2026-12-19/a.jpg", "2026-12-19/b.jpg")),
        MealPhoto.Turn("assistant", emptyList()),
        MealPhoto.Turn("user", emptyList()),
        MealPhoto.Turn("assistant", emptyList()),
    )

    @Test fun `LK-60 a row whose photo is kept shows it, after removal it shows the lettered tile`() {
        val kept = mutableSetOf("2026-12-19/a.jpg")
        assertEquals("2026-12-19/a.jpg", MealPhoto.sourcePhoto(turns, 1) { it in kept })
        assertEquals("2026-12-19/a.jpg", MealPhoto.keptPhoto(turns[0].photos) { it in kept })
        kept.clear() // retention removed the photo
        assertNull(MealPhoto.sourcePhoto(turns, 1) { it in kept })
        assertNull(MealPhoto.keptPhoto(turns[0].photos) { it in kept })
    }

    @Test fun `LK-60 only the user message that started the turn counts`() {
        assertNull(MealPhoto.sourcePhoto(turns, 3) { true })
        assertNull(MealPhoto.sourcePhoto(turns, 0) { true })
    }
}
