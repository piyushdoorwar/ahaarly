package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.ui.theme.AppIcons
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedGlyphTest {
    @Test fun `LK-73 the bookmark fills once the food is saved and other glyphs never change`() {
        assertEquals(AppIcons.savedFood, savedGlyph(AppIcons.savedFood, savedLocally = false))
        assertEquals(AppIcons.savedFoodDone, savedGlyph(AppIcons.savedFood, savedLocally = true))
        assertEquals(AppIcons.packagedFood, savedGlyph(AppIcons.packagedFood, savedLocally = true))
    }

    @Test fun `LK-73 the glyph cross-fades in 150ms and the snackbar offers View`() {
        fun read(path: String) = listOf(File(path), File("app", path)).first(File::exists).readText()
        val row = read("src/main/java/com/piyushdoorwar/ahaarly/ui/day/TurnOutcomes.kt")
        assertTrue(row.contains("Crossfade(savedGlyph(icon, savedLocally)"))
        assertTrue(row.contains("AhaarlyMotion.inPlace(com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion.SMALL)"))
        val main = read("src/main/java/com/piyushdoorwar/ahaarly/MainActivity.kt")
        val snackbar = main.substringAfter("LK-73: the snackbar offers View").substringBefore("}) { Text(\"View\") }")
        assertTrue(snackbar.contains("nav.navigate(\"my_foods\")"))
        val icon = read("src/main/res/drawable/ic_saved_food_done.xml")
        assertTrue("IC-01 fill 1 of the same symbol", icon.startsWith("<!-- Material Symbols Outlined: bookmark_fill1 "))
    }
}
