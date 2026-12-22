package com.piyushdoorwar.ahaarly.core.model

import com.piyushdoorwar.ahaarly.core.chat.ChatPayload
import com.piyushdoorwar.ahaarly.core.chat.AlcoholWords
import com.piyushdoorwar.ahaarly.core.chat.DrinkLink
import com.piyushdoorwar.ahaarly.core.chat.SkillValidation
import com.piyushdoorwar.ahaarly.core.chat.validateDrink
import com.piyushdoorwar.ahaarly.core.chat.validateSavedUpdate
import com.piyushdoorwar.ahaarly.core.proposal.DrinkProposal
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HydrationAttributeTest {
    private val nutrients = mapOf("kcal" to 0.0, "protein_g" to 0.0, "carbs_g" to 0.0, "fat_g" to 0.0)
    private val fizz = MyFood("Invented fizzy water", portion = 100.0, unit = "ml", nutrients = nutrients,
        counts_in_hydration = true)

    @Test fun `MF-19 attribute round trips and an older payload restores as Not set`() {
        val restored = Json.decodeFromString<MyFood>(Json.encodeToString(fizz))
        assertEquals(true, restored.counts_in_hydration)
        assertEquals(false, Json.decodeFromString<MyFood>(Json.encodeToString(fizz.copy(counts_in_hydration = false))).counts_in_hydration)
        val old = Json { ignoreUnknownKeys = true }.decodeFromString<MyFood>("""{"name":"Invented tea","portion":1.0,"unit":"cup"}""")
        assertNull(old.counts_in_hydration)
        assertNull(Json.decodeFromString<MyFood>(Json.encodeToString(fizz.copy(counts_in_hydration = null))).counts_in_hydration)
    }

    @Test fun `MF-19 editing the attribute leaves nutrients and issues untouched`() {
        val edited = fizz.copy(counts_in_hydration = false)
        assertEquals(fizz.nutrients, edited.nutrients)
        assertTrue(edited.issues().isEmpty())
        assertTrue(fizz.sameProductValues(edited))
    }

    @Test fun `DH-38 volume scales from an mL portion or a volume equivalent and a weight-only food adds none`() {
        assertEquals(250.0, fizz.volumeMl(250.0, "ml")!!, 0.0)
        assertEquals(500.0, fizz.volumeMl(0.5, "l")!!, 0.0)
        val cup = MyFood("Invented chaas", portion = 1.0, unit = "glass", equivalent_amount = 200.0, equivalent_unit = "ml",
            nutrients = nutrients, counts_in_hydration = true)
        assertEquals(400.0, cup.volumeMl(2.0, "glass")!!, 0.0)
        assertTrue(cup.hasVolumePortion)
        val weightOnly = MyFood("Invented bar", portion = 40.0, unit = "g", nutrients = nutrients, counts_in_hydration = true)
        assertNull(weightOnly.volumeMl(40.0, "g"))
        assertFalse(weightOnly.hasVolumePortion)
        assertNull(fizz.volumeMl(0.0, "ml"))
    }

    @Test fun `SK-65 a draft carries counts_as_fluid into the saved food and null stays Not set`() {
        fun draft(fluid: String) = """{"capture_source":"ai_estimate","name":"Invented soda","brand":null,"size":null,"aliases":[],
            "portion":250.0,"unit":"ml","equivalent_amount":null,"equivalent_unit":null,"values":[],"kcal":0,"protein_g":0,
            "carbs_g":0,"fat_g":0,"packaged":false,"counts_as_fluid":$fluid}"""
        assertEquals(true, ChatPayload.editorDraft(draft("true")).counts_in_hydration)
        assertEquals(false, ChatPayload.editorDraft(draft("false")).counts_in_hydration)
        assertNull(ChatPayload.editorDraft(draft("null")).counts_in_hydration)
    }

    @Test fun `MF-19 a saved choice survives a Claude update and Claude only fills a Not set food`() {
        val off = fizz.copy(counts_in_hydration = false)
        val kept = (validateSavedUpdate(off, fizz, "make it 300 ml", "") as SkillValidation.Valid).payload
        assertEquals(false, kept.counts_in_hydration)
        val filled = (validateSavedUpdate(fizz.copy(counts_in_hydration = null), fizz, "rename", "") as SkillValidation.Valid).payload
        assertEquals(true, filled.counts_in_hydration)
    }

    @Test fun `SK-66 a drink linked to an alcohol item is rejected with the DH-11 reason`() {
        val drink = DrinkProposal("Invented beer", false, 330.0, food_item_index = 0)
        val result = validateDrink(drink, 0, null, listOf(DrinkLink("a", name = "Invented lager beer")), null)
        assertEquals("alcohol_drink", (result as SkillValidation.Invalid).errors.single().code)
        assertTrue(result.errors.single().reason.contains("alcohol does not count in hydration (DH-11)"))
        val ok = validateDrink(drink.copy(name = "Invented soda"), 0, null, listOf(DrinkLink("a", name = "Invented soda")), null)
        assertTrue(ok is SkillValidation.Valid)
    }

    @Test fun `SK-66 alcohol keywords catch spirits and wine but not alcohol free or ordinary drinks`() {
        listOf("Whisky", "Red wine", "Two beers", "Gin and tonic").forEach { assertTrue(it, AlcoholWords.named(it)) }
        listOf("Zero Sparkling Yuzu Orange", "Non-alcoholic beer", "Alcohol free wine", "Buttermilk", "Chaas", "Tomato soup",
            "Ginger tea").forEach { assertFalse(it, AlcoholWords.named(it)) }
    }
}
