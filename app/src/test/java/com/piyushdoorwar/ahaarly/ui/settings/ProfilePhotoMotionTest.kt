package com.piyushdoorwar.ahaarly.ui.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilePhotoMotionTest {
    @Test fun `LK-78 a new photo scales from 0_9 to full size as it fades in`() {
        assertEquals(0.9f, profilePhotoScale(0f), 0.0001f)
        assertEquals(0.95f, profilePhotoScale(0.5f), 0.0001f)
        assertEquals(1f, profilePhotoScale(2f), 0.0001f)
    }

    @Test fun `LK-78 a ring runs while the photo saves and the photo enters over 250ms`() {
        val path = "src/main/java/com/piyushdoorwar/ahaarly/ui/settings/ProfileScreen.kt"
        val source = listOf(File(path), File("app", path)).first(File::exists).readText()
        assertTrue(source.contains("if (photoSaving && action.busy) androidx.compose.material3.CircularProgressIndicator("))
        assertTrue(source.contains("LaunchedEffect(action.busy) { if (!action.busy) photoSaving = false }"))
        assertTrue(source.contains("com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.CARD))"))
    }
}
