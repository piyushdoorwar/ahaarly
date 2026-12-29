package com.piyushdoorwar.ahaarly.ui.components

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import com.piyushdoorwar.ahaarly.core.model.MyFood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedFormTest {
    private val scope = SaverScope { true }

    @Test fun `QR-04 the open row comes back as it was, and nothing open stays nothing`() {
        val saver = openRowSaver(MyFood.serializer())
        val food = MyFood(name = "Invented laddu, large", portion = 40.0, unit = "g", nutrients = mapOf("kcal" to 180.5))
        val kept = with(saver) { scope.save(mutableStateOf<MyFood?>(food)) }!!
        assertEquals(food, saver.restore(kept)!!.value)
        val none = with(saver) { scope.save(mutableStateOf<MyFood?>(null)) }!!
        assertNull(saver.restore(none)!!.value)
        assertNull("a row an older version wrote is not worth a crash", saver.restore("{\"nutrients\":4}")!!.value)
    }

    @Test fun `QR-04 typed nutrient values come back, half-typed ones too`() {
        val typed = mutableStateMapOf("kcal" to "18", "protein_g" to "", "fat_g" to "2,")
        val kept = with(typedValuesSaver) { scope.save(typed) }!!
        assertEquals(typed.toMap(), typedValuesSaver.restore(kept)!!.toMap())
    }
}
