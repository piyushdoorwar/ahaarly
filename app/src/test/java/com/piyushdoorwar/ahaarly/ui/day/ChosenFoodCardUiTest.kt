package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChosenFoodCardUiTest {
    private fun source(name: String) = listOf("src/main", "app/src/main").map { File("$it/java/com/piyushdoorwar/ahaarly/ui/day/$name") }
        .first(File::exists).readText()
    private val food = FoodEntry("one", "2026-12-10", 1, 0, "lunch", "Invented dal", null, 1.0, "bowl", 160.0, 9.0, 20.0, 1.0,
        null, "{}", "high", null, source = "my_food", proposal_message_id = "card", my_food_id = "dal", created_at = 1, updated_at = 1)
    private val drink = DrinkEntry("drink", food.date, 1, 0, food.name, false, 250.0, food.id, "card", "proposed")

    @Test fun `CF-24 HC-11 an out-of-range value is named and blocks Save`() {
        assertNull(chosenSaveIssue(listOf(food), listOf(drink)))
        assertEquals("Energy outside Health Connect's range", chosenSaveIssue(listOf(food.copy(kcal = 1e9)), emptyList()))
        assertEquals("Drink volume is outside the supported range", chosenSaveIssue(listOf(food), listOf(drink.copy(volumeMl = 100_001.0))))
        assertEquals("Enter a quantity above 0, up to 100,000.", chosenSaveIssue(listOf(food.copy(quantity = 150_000.0)), emptyList()))
    }

    @Test fun `CF-23 a unit the food cannot convert blocks Apply with its reason`() {
        val values = mapOf("kcal" to "1", "protein_g" to "1", "carbs_g" to "1", "fat_g" to "1")
        val parsed = values.mapValues { it.value.toDouble() }
        assertEquals("Use the saved unit or its known weight or volume.",
            foodEntryEditReason("Dal", "ladle", true, true, true, values, parsed, measureValid = false))
        assertNull(foodEntryEditReason("Dal", "g", true, true, true, values, parsed))
    }

    @Test fun `CF-24 the card says it is saving or failed, and the thread does not repeat it`() {
        val saving = ChatAction(busy = true, status = "Saving on this device…", cardMessageId = "card")
        assertTrue(saving.shownOnCard)
        assertTrue(ChatAction(error = "Phone storage is full", cardMessageId = "card").shownOnCard)
        assertFalse("syncing is told by the thread", saving.copy(status = "Syncing…").shownOnCard)
        assertFalse(ChatAction(error = "Other", cardMessageId = null).shownOnCard)
    }

    @Test fun `CF-20 one Save path serves the review sheet and the card`() {
        val screen = source("DayScreen.kt")
        assertEquals("the shared save and the web contribution review", 2, Regex("vm\\.approve\\(").findAll(screen).count())
        assertTrue("onSave = { saveProposal(message.id, listOf(row), presentation.drinks, onCard = true) }" in screen)
        assertTrue("saveProposal(messageId, reviewRows, reviewDrinks, reviewLinked" in screen)
        assertTrue("message.isSelectFoodReply() && it.edit_snapshot == null }?.let { row ->" in screen)
    }

    @Test fun `CF-20 CF-26 the picker is the only step and passes the moment of the tap`() {
        val flow = source("ChosenFoodFlow.kt")
        assertFalse("SavedServingDialog" in flow || "Add to chat" in flow || "FormSheet" in flow)
        assertTrue(flow.indexOf("val chosenAt = ZonedDateTime.now()") < flow.indexOf("sheet.hide()"))
    }

    @Test fun `CF-25 a food that needs review keeps the picker open and says why under it`() {
        val picker = source("ChosenFoodFlow.kt").substringAfter("internal fun SavedFoodPicker(")
        val tap = picker.substringAfter("if (chosen != null) return@SavedFoodPickerRow").substringBefore("scope.launch")
        assertTrue(tap.indexOf("issues().isNotEmpty()") in 0 until tap.indexOf("chosen = group + menu.id"))
        assertTrue("return@SavedFoodPickerRow" in tap)
        assertTrue("SavedServingIssue.DETAILS.message" in picker && "ReasonLine(problem" in picker)
    }

    @Test fun `CF-24 only the Select food card shortens the hydration line, and TalkBack still reads the volume`() {
        val ui = source("ProposalUi.kt")
        val line = ui.substringAfter("internal fun FluidLine(").substringBefore("private fun NoAmountNote(")
        assertEquals("the card alone asks for it", 1, Regex("volumeOnFoodLine = chosen != null").findAll(ui).count())
        assertTrue("FluidLine(row, drinks.firstOrNull { it.foodEntryId == row.id }, !saving, fluid, onEditDrink)" in ui)
        assertTrue("volumeOnFoodLine: Boolean = false" in line && "\"Counts in hydration, \${d(ml, \"mL\")} millilitres\"" in line)
        assertEquals("Count in hydration, 500 millilitres, on", fluidSwitchDescription(500.0, true))
    }

    @Test fun `CF-24b the card has no bookmark and its discard names a food, not an estimate`() {
        val card = source("ProposalUi.kt").substringAfter("fun ProposalCard(").substringBefore("data class ChosenCardControls(")
        assertTrue("val bookmarks = onSaveFood != null && resolution == null && chosen == null" in card)
        assertTrue("if (bookmarks) Box(Modifier.size(48.dp)" in card)
        assertEquals("Food discarded", FOOD_DISCARDED_LINE)
        assertTrue("if (message.isSelectFoodReply()) FOOD_DISCARDED_LINE else DISCARDED_LINE" in source("DayScreen.kt"))
    }

    @Test fun `CF-24b the row editor takes its chips from the card, and keeps CF-16 elsewhere`() {
        val editor = source("ProposalUi.kt").substringAfter("internal fun FoodEditor(").substringBefore("internal fun foodEntryEditReason(")
        assertTrue("val selected = if (card == null) chip else" in editor && "if (card != null) unit = oneUnit" in editor)
        assertTrue("val oneQuantity = card?.quantity ?: row.quantity" in editor)
        assertTrue("figures left alone with scaling off are kept as mine", "changed + kept" in editor)
    }

    @Test fun `CF-24b DH-35a the Off choice is read from storage, not from the screen`() {
        val screen = source("DayScreen.kt")
        assertTrue("content.actions.mapNotNull { it.switchedOffDrink() }" in screen)
        assertTrue("switchedOff = row.id in offFluids" in screen)
        assertFalse("offDrinks" in screen)
        assertTrue("the volume it had comes before the saved food's own",
            "drink?.volumeMl ?: controls.restorable[food.id] ?: controls.candidates[food.id]" in source("ProposalUi.kt"))
    }

    @Test fun `CF-22 CF-24 the card repeats neither the amount nor the food's name, and has no summary of one item`() {
        val card = source("ProposalUi.kt").substringAfter("private fun ChosenFoodReview(").substringBefore("fun ReviewSheet(")
        assertTrue("PlanEdit.scales.forEach" in card && "AllergenLines(report" in card && "AllergenDishNote()" in card)
        assertFalse("AllergenSummary(" in card || "Text(row.name" in card || "row.quantity" in card)
    }
}
