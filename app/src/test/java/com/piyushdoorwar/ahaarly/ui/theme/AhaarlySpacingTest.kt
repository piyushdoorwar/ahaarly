package com.piyushdoorwar.ahaarly.ui.theme

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AhaarlySpacingTest {
    @Test
    fun `LK-36 approved spacing scale and LK-38 page gutter stay stable`() {
        assertEquals(
            listOf(2.dp, 4.dp, 8.dp, 12.dp, 16.dp, 24.dp, 32.dp),
            with(AhaarlySpacing) { listOf(xxs, xs, s, m, l, xl, xxl) },
        )
    }

    @Test
    fun `LK-36 core screen direct spacing uses shared tokens`() {
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui"
        val root = listOf(File(relative), File("app", relative)).firstOrNull { it.isDirectory }
            ?: error("Cannot locate Android UI sources")
        val calls = Regex("""\b(?:padding|PaddingValues|spacedBy)\((?:[^()]|\([^()]*\))*\)""")
        val literals = Regex("""\b(?:[2-9]|1[0-9]|20|24|28|32)\.dp\b""")
        val screens = listOf(
            "settings/SettingsScreen.kt", "settings/BackupScreen.kt", "settings/UsageScreen.kt",
            "day/ChatComposer.kt", "day/DayScreen.kt", "day/FoodLogScreen.kt",
            "foods/MyFoodsScreen.kt", "foods/MyFoodEditor.kt", "dashboard/DashboardScreen.kt",
            "components/ActionSheet.kt", "components/PageBand.kt", "components/BrandControls.kt",
            "components/AppNavigationRow.kt", "components/SelectField.kt", "components/CaptureSheet.kt",
            "settings/ProfileScreen.kt", "settings/HealthConnectScreen.kt", "dashboard/DrinkLogScreen.kt",
            "day/LocalLabelEditorDialog.kt", "day/ReplyReportSheet.kt", "day/ChatActionCard.kt",
            "day/ChoiceCard.kt", "day/MealPlanCard.kt", "auth/SignInScreen.kt",
            "barcode/BarcodeScannerSheet.kt", "foods/CatalogSeedScreen.kt",
            "day/ReceiptFollowUps.kt", "foods/FoodDetail.kt",
        )
        val violations = screens.flatMap { path ->
            calls.findAll(File(root, path).readText()).filter { literals.containsMatchIn(it.value) }
                .map { "$path: ${it.value}" }.toList()
        }
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }

    @Test
    fun `UC-37 pages keep 24dp between groups and Daily targets has three`() {
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui/settings"
        val root = listOf(File(relative), File("app", relative)).firstOrNull { it.isDirectory }
            ?: error("Cannot locate Android UI sources")
        assertTrue(File(root, "SettingsScreen.kt").readText().contains("groupSpacing: Dp = AhaarlySpacing.xl"))
        val profile = File(root, "ProfileScreen.kt").readText()
        listOf("Calories and protein", "Activity", "Water").forEach {
            assertTrue(it, profile.contains("ProfileFormSection(\"$it\")"))
        }
    }
}
