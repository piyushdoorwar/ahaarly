package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.piyushdoorwar.ahaarly.core.barcode.PackagedSave
import com.piyushdoorwar.ahaarly.data.db.packagedSaveAction
import com.piyushdoorwar.ahaarly.data.db.packagedShareId
import com.piyushdoorwar.ahaarly.data.db.PACKAGED_SHARE
import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import com.piyushdoorwar.ahaarly.data.db.asMyFood
import org.junit.Test

class TurnOutcomesTest {
    @Test fun `OC-07 one receipt groups food by meal and folds a drink into its food`() {
        val chaach = FoodEntry(
            id = "chaach", date = "2026-12-10", eaten_at = 1, eaten_at_offset = 0,
            meal_type = "snack", name = "Chaach", brand = null, quantity = 250.0, unit = "mL",
            kcal = 109.0, protein_g = 13.0, carbs_g = 11.0, fat_g = 1.0, fiber_g = null, nutrients = "{}",
            confidence = "high", note = null, proposal_message_id = "turn", status = "synced",
            created_at = 1, updated_at = 1,
        )
        val fruit = chaach.copy(id = "fruit", name = "Banana")
        val fluid = DrinkEntry("linked", chaach.date, 1, 0, "Chaach", false, 250.0, foodEntryId = chaach.id)
        val water = fluid.copy(id = "water", label = "Water", foodEntryId = null, plainWater = true)
        val outcomes = loggedOutcomes(listOf(chaach, fruit), emptyList(), listOf(fluid, water), listOf(fluid))

        val foodRow = outcomes.foods.single()
        assertEquals(MealType.SNACK, foodRow.meal)
        assertEquals(listOf(chaach, fruit), foodRow.items.map(LoggedOutcomeItem::food))
        assertEquals(fluid, foodRow.items.first().fluid)
        assertNull(foodRow.items.last().fluid)
        assertEquals(listOf(water), outcomes.drinks)
        val capture = PackagedSave(chaach.asMyFood(), listOf("brand"))
        val marker = packagedSaveAction(chaach.id, "turn", capture)
        val share = ChatActionRow(packagedShareId(chaach.id), "turn", PACKAGED_SHARE, "{}", "queued")
        val packaged = packagedReceiptRows(listOf(chaach, chaach), listOf(marker.copy(state = "created"), share))
        assertEquals(1, packaged.size)
        assertEquals("Saved to My Foods", packaged.single().title)
        assertEquals("Catalog sharing queued", packaged.single().shareStatus)
        assertEquals("Save to My Foods?", packagedReceiptRows(listOf(chaach), listOf(marker)).single().title)
        assertEquals("Already in My Foods", packagedReceiptRows(listOf(chaach), listOf(marker.copy(state = "matched"))).single().title)
        assertTrue(packagedReceiptRows(listOf(chaach), listOf(marker.copy(state = "undone"))).isEmpty())
        assertTrue(packagedReceiptRows(listOf(chaach), listOf(marker.copy(state = "skipped"))).isEmpty())
        assertEquals("Shared with Ahaarly", packagedReceiptRows(listOf(chaach),
            listOf(marker.copy(state = "undone"), share.copy(state = "shared"))).single().title)
        assertTrue(packagedReceiptRows(listOf(chaach.copy(my_food_id = "saved")), listOf(marker)).isEmpty())
    }

    @Test fun `PK-09 PK-10 matches and incomplete products retain distinct outcomes`() {
        assertEquals("Update saved food", packagedReceiptTitle("different", true))
        assertEquals("Saved food match needs review", packagedReceiptTitle("ambiguous", false))
        assertEquals("Save to My Foods?", packagedReceiptTitle("ready", false))
        assertNull(packagedReceiptTitle("ready", true))
        assertNull(packagedReceiptTitle("undone", false))
        assertNull(packagedReceiptTitle("unknown", false))
    }

    @Test fun `PK-18 catalog status never presents consent or failed attempts as shared`() {
        assertNull(catalogReceiptStatus("consent"))
        assertNull(catalogReceiptStatus("not_shared"))
        assertEquals("Shared with Ahaarly", catalogReceiptStatus("shared"))
        assertEquals("Already in the Ahaarly catalog", catalogReceiptStatus("already_listed"))
    }
}
