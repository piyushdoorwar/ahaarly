package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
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

    @Test fun `DH-48 a drink turn card follows the drink and says when it was removed`() {
        val content = """[{"type":"tool_use","id":"toolu_local_drink_a","input":{"items":[],"drinks":[{"name":"Water","plain_water":true,"volume_ml":250.0,"food_date":"2026-12-22"}]}}]"""
        val message = ChatMessage("turn", "2026-12-22", "assistant", null, api_content = content, created_at = 5)
        val drink = DrinkEntry("d", "2026-12-22", 1, 0, "Water", true, 250.0, proposalMessageId = "turn")
        assertEquals(DrinkOutcomeKind.ADDED, drinkTurnRows(message, listOf(drink)).single().outcomeKind())
        // A restore resets the version, so the change is read from what the turn recorded.
        assertEquals(DrinkOutcomeKind.UPDATED,
            drinkTurnRows(message, listOf(drink.copy(volumeMl = 300.0))).single().outcomeKind())
        val removed = drinkTurnRows(message, emptyList()).single()
        assertEquals(DrinkOutcomeKind.REMOVED, removed.outcomeKind())
        assertEquals("Water", removed.label)
        assertEquals(1, loggedOutcomes(emptyList(), emptyList(), listOf(removed), emptyList()).drinks.size)
    }

    private fun food(id: String, turn: String, name: String = "Zero Sparkling Yuzu Orange") = FoodEntry(
        id = id, date = "2026-12-10", eaten_at = 1_765_000_000_000, eaten_at_offset = 0,
        meal_type = "unknown", name = name, brand = null, quantity = 250.0, unit = "mL",
        kcal = 0.0, protein_g = 0.0, carbs_g = 0.0, fat_g = 0.0, fiber_g = null, nutrients = "{}",
        confidence = "high", note = null, proposal_message_id = turn, status = "synced", created_at = 1, updated_at = 1)

    @Test fun `OC-08 OC-09 a drink linked to an earlier turn's food gets its own Added to hydration row`() {
        val earlier = food("food-1", "turn-1")
        val drink = DrinkEntry("drink-1", earlier.date, earlier.eaten_at, 0, earlier.name, false, 250.0,
            foodEntryId = earlier.id, proposalMessageId = "turn-2", status = "synced")
        // The second turn saved no food of its own: before OC-08 this rendered as a blank card.
        val outcomes = loggedOutcomes(emptyList(), emptyList(), listOf(drink), listOf(drink))
        assertTrue(outcomes.foods.isEmpty())
        assertEquals(listOf(drink), outcomes.drinks)
        assertEquals("Linked to Food log: Zero Sparkling Yuzu Orange, Other, 05:46", linkedFoodLine(drink, earlier))
        assertEquals("Added to hydration, Zero Sparkling Yuzu Orange, 250 millilitres, linked to Food log entry Zero Sparkling Yuzu Orange",
            hydrationOutcomeDescription(drink, earlier))
        assertNull(linkedFoodLine(drink, null))
        // The first turn does not claim the later drink as its own "counted as fluid" line.
        val firstTurn = loggedOutcomes(listOf(earlier), emptyList(), emptyList(), listOf(drink))
        assertNull(firstTurn.foods.single().items.single().fluid)
    }

    @Test fun `OC-03 OC-08 the same turn folds the drink into the food and adds no extra row`() {
        val fresh = food("food-2", "turn-3")
        val drink = DrinkEntry("drink-2", fresh.date, fresh.eaten_at, 0, fresh.name, false, 250.0,
            foodEntryId = fresh.id, proposalMessageId = "turn-3", status = "synced")
        val outcomes = loggedOutcomes(listOf(fresh), emptyList(), listOf(drink), listOf(drink))
        assertEquals(drink, outcomes.foods.single().items.single().fluid)
        assertTrue(outcomes.drinks.isEmpty())
        val water = drink.copy(id = "water", label = "Water", foodEntryId = null, plainWater = true)
        assertEquals(listOf(water), loggedOutcomes(emptyList(), emptyList(), listOf(water), emptyList()).drinks)
    }

    @Test fun `OC-09 no turn with a stored outcome produces zero rows`() {
        val earlier = food("food-3", "turn-1")
        val shapes = listOf(
            loggedOutcomes(listOf(earlier), emptyList(), emptyList(), emptyList()),
            loggedOutcomes(emptyList(), listOf(earlier.copy(status = "edited")), emptyList(), emptyList()),
            loggedOutcomes(emptyList(), emptyList(), listOf(DrinkEntry("d", earlier.date, 1, 0, "Tea", false, 200.0,
                foodEntryId = "gone", proposalMessageId = "turn-4", status = "local")), emptyList()),
        )
        shapes.forEach { assertTrue(it.foods.isNotEmpty() || it.drinks.isNotEmpty()) }
    }

    @Test fun `OC-08 a re-saved drink says Updated drink and a removed one says Removed from hydration`() {
        val d = DrinkEntry("d", "2026-12-10", 1, 0, "Fizz", false, 250.0, status = "synced", syncVersion = 1)
        assertEquals(DrinkOutcomeKind.ADDED, d.outcomeKind())
        assertEquals(DrinkOutcomeKind.UPDATED, d.copy(syncVersion = 2).outcomeKind())
        val gone = d.copy(status = "pending_delete")
        assertEquals(DrinkOutcomeKind.REMOVED, gone.outcomeKind())
        assertEquals(listOf(gone), loggedOutcomes(emptyList(), emptyList(), listOf(gone), emptyList()).drinks)
        assertTrue(hydrationOutcomeDescription(gone, null, DrinkOutcomeKind.REMOVED).startsWith("Removed from hydration, Fizz"))
    }

    @Test fun `OC-09 an unrecognised outcome yields a generic Saved row`() {
        val outcomes = loggedOutcomes(emptyList(), emptyList(), emptyList(), emptyList(), other = listOf("Thing"))
        assertEquals(listOf("Thing"), outcomes.other)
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
