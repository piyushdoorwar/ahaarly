package com.piyushdoorwar.ahaarly.ui

import androidx.compose.ui.unit.dp
import com.piyushdoorwar.ahaarly.ui.components.TabBarMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Spec 30 LK-111..115: the parts of the look that can be checked without a device. */
class RuledLookTest {
    private val root = "src/main/java/com/piyushdoorwar/ahaarly/ui".let { relative ->
        listOf(File(relative), File("app", relative)).first { it.isDirectory }
    }
    private fun source(path: String) = File(root, path).readText()

    @Test fun `LK-111 every segmented control is the one with the tinted selected segment`() {
        val material = root.walkTopDown().filter { it.isFile && "SegmentedButton" in it.readText() }.map { it.name }.toList()
        assertEquals(emptyList<String>(), material)
        val control = source("components/SegmentedControl.kt")
        assertTrue("background(colors.surfaceRaised)" in control)
        assertTrue("if (chosen) Modifier.background(colors.primaryTint)" in control)
        assertTrue("if (chosen) colors.accent else colors.muted" in control)
        listOf("components/AppTabs.kt", "dashboard/DashboardOverview.kt", "settings/UsageScreen.kt",
            "settings/CalorieGoalFields.kt").forEach { assertTrue(it, "SegmentedControl(" in source(it)) }
    }

    @Test fun `LK-112 the current tab's bar is 3dp, inset 16dp`() {
        assertEquals(3.dp, TabBarMark.thickness)
        assertEquals(16.dp, TabBarMark.inset)
        assertTrue("rail = true" in source("components/AppTabs.kt"))
    }

    @Test fun `LK-113 the total leads the proposal card and the main action fills the row`() {
        val card = source("day/ProposalUi.kt").substringAfter("fun ProposalCard(").substringBefore("fun ReviewSheet(")
        assertTrue("titleLarge.copy(fontFeatureSettings = \"tnum\")" in card)
        assertTrue("surfaceSubtle" !in card)
        assertTrue("onClick = onReview, modifier = Modifier.weight(1f)" in card)
    }

    @Test fun `DX-20 the card is a list with a bookmark, a hydration chip and This meal`() {
        val file = source("day/ProposalUi.kt")
        val card = file.substringAfter("fun ProposalCard(").substringBefore("fun ReviewSheet(")
        assertTrue("\"This meal\"" in card && "\"Total\"" !in card)
        assertTrue("ColumnLabel(" !in card && "Text(\"Save to My Foods\")" !in card)
        assertTrue("\"In My Foods\"" in card && "to My Foods\"" in card)
        assertTrue("compact = chosen == null" in card && "compact = " !in file.substringAfter("fun ReviewSheet("))
    }

    @Test fun `LK-114 the day's energy is the largest figure and macros carry series dots`() {
        val totals = source("day/FoodLogScreen.kt").substringAfter("private fun FoodLogTotals").substringBefore("mealCardSlice")
        assertTrue("headlineMedium" in totals)
        assertTrue("listOf(colors.series3, colors.series1, colors.series2)" in totals)
    }
}
