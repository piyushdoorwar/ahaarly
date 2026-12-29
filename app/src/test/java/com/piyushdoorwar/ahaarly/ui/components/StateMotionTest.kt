package com.piyushdoorwar.ahaarly.ui.components

import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StateMotionTest {
    private fun file(path: String) = listOf(File(path), File("../$path")).first { it.isFile }.readText()

    @Test fun `LK-109 the bars follow the reported level and never disappear`() {
        assertEquals(0f, listeningLevel(-2f), 0f)
        assertEquals(0.5f, listeningLevel(4f), 0.001f)
        assertEquals(1f, listeningLevel(40f), 0f)
        assertEquals(0f, listeningLevel(Float.NaN), 0f)
        (0..2).forEach { assertEquals(0.25f, listeningBar(0f, it), 0f) }
        assertEquals(1f, listeningBar(1f, 1), 0f)
        assertTrue(listeningBar(1f, 0) < 1f)
    }

    @Test fun `LK-110 every token in the motion table exists`() {
        val table = file("spec/30-app-look.md").substringAfter("| Moment | What moves | Token | Rule |").substringBefore("*(test:")
        val tokens = Regex("`(\\w+)(\\(\\))?`").findAll(table).map { it.groupValues[1] }.toSet()
        assertTrue(tokens.size >= 9)
        val declared = AhaarlyMotion::class.java.declaredFields.map { it.name } + AhaarlyMotion::class.java.declaredMethods.map { it.name.substringBefore('-') }
        tokens.forEach { assertTrue(it, it in declared) }
    }

    @Test fun `LK-103 LK-107 content settles from a live value, so a refresh or a return does not replay it`() {
        val source = file("app/src/main/java/com/piyushdoorwar/ahaarly/ui/components/StateMotion.kt")
            .substringAfter("fun Modifier.settlesIn(").substringBefore("/** LK-106")
        assertTrue("animateFloatAsState(if (loading) 0f else 1f" in source)
        assertTrue("LaunchedEffect" !in source)
    }
}
