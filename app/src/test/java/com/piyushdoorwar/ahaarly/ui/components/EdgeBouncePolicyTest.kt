package com.piyushdoorwar.ahaarly.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeBouncePolicyTest {
    @Test fun `LK-53 a pull moves with growing resistance and never passes the limit`() {
        assertEquals(20f, EdgeBouncePolicy.pull(0f, 40f, 96f), 0.001f)
        val second = EdgeBouncePolicy.pull(20f, 40f, 96f)
        assertTrue(second > 20f && second < 40f)
        var offset = 0f
        repeat(200) { offset = EdgeBouncePolicy.pull(offset, 80f, 96f) }
        assertTrue(offset <= 96f)
        assertTrue(EdgeBouncePolicy.pull(0f, -40f, 96f) < 0f)
    }

    @Test fun `LK-53 dragging back undoes the pull first`() {
        assertEquals(20f, EdgeBouncePolicy.release(30f, -10f), 0.001f)
        assertEquals(0f, EdgeBouncePolicy.release(30f, -50f), 0.001f)
        assertEquals(30f, EdgeBouncePolicy.release(30f, 10f), 0.001f)
    }

    @Test fun `LK-53 a fling bump is capped`() {
        assertEquals(600f, EdgeBouncePolicy.bumpVelocity(1000f, 4000f), 0.001f)
        assertEquals(-2400f, EdgeBouncePolicy.bumpVelocity(-9000f, 4000f), 0.001f)
    }

    @Test fun `LK-53 the main screens use the edge bounce and the theme turns off the stretch`() {
        fun source(path: String): String {
            val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui/$path"
            return listOf(File(relative), File("app", relative)).first { it.isFile }.readText()
        }
        listOf("day/DayScreen.kt", "day/FoodLogScreen.kt", "foods/MyFoodsScreen.kt", "dashboard/DashboardScreen.kt",
            "dashboard/DrinkLogScreen.kt", "settings/SettingsScreen.kt").forEach { path ->
            assertTrue(path, source(path).contains(".edgeBounce()"))
        }
        assertTrue(source("theme/Theme.kt").contains("LocalOverscrollFactory provides null"))
    }

    @Test
    fun `LK-53 a pulled list is clipped to its resting area`() {
        val relative = "src/main/java/com/piyushdoorwar/ahaarly/ui/components/EdgeBounce.kt"
        val source = listOf(java.io.File(relative), java.io.File("app", relative)).first { it.isFile }.readText()
        assertTrue(source.contains(".clipToBounds().graphicsLayer { translationY"))
    }
}
