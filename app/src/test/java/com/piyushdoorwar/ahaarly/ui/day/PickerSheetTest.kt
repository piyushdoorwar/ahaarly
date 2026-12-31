package com.piyushdoorwar.ahaarly.ui.day

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerSheetTest {
    private val source = listOf(
        File("src/main/java/com/piyushdoorwar/ahaarly/ui/day/ChosenFoodFlow.kt"),
        File("app/src/main/java/com/piyushdoorwar/ahaarly/ui/day/ChosenFoodFlow.kt"),
    ).first(File::exists).readText()

    @Test fun `LK-72 the saved-food picker is a half-height sheet that hides before its card is added`() {
        val picker = source.substringAfter("internal fun SavedFoodPicker(").substringBefore("internal fun SavedFoodPickerRow(")
        // NV-17: only a short window skips the half height, where half would show no foods.
        assertTrue(picker.contains("LocalWindowShape.current.short"))
        assertTrue(picker.contains("rememberModalBottomSheetState(skipPartiallyExpanded = remember { short })"))
        assertTrue(picker.contains("ModalBottomSheet("))
        assertTrue("search sits above the scrolling list", picker.indexOf("OutlinedTextField(") < picker.indexOf("LazyColumn("))
        assertTrue(picker.contains("staggerIn(query.isEmpty(), index, AhaarlyMotion.PICKER_STAGGER, 8)"))
        assertTrue(Regex("""sheet\.hide\(\)\s+onPick\(menu, chosenAt\)""").containsMatchIn(picker))
        assertTrue("the old dialog is gone", !picker.contains("AlertDialog("))
    }

    @Test fun `LK-72 the keyboard raises the picker to full height and the list ends above it`() {
        val picker = source.substringAfter("internal fun SavedFoodPicker(").substringBefore("internal fun SavedFoodPickerRow(")
        assertTrue(picker.contains("WindowInsets.ime.getBottom("))
        assertTrue(picker.contains("if (typing) sheet.expand()"))
        assertTrue(picker.contains(".imePadding()"))
    }

    @Test fun `LK-72 each picker row is 56dp with tile, name, serving and kcal`() {
        val row = source.substringAfter("internal fun SavedFoodPickerRow(")
        assertTrue(row.contains("heightIn(min = 56.dp)"))
        assertTrue(row.contains("FoodInitialTile("))
        assertTrue(row.contains("food?.serving"))
        assertTrue(row.contains("nutrients?.get(\"kcal\")"))
        assertTrue(row.contains("colors.primaryTint"))
    }
}
