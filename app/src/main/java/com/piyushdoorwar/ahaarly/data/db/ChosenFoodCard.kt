package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.chat.ChosenAmount
import com.piyushdoorwar.ahaarly.core.chat.ChosenFood
import com.piyushdoorwar.ahaarly.core.allergen.isPackaged
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.RecordIds
import com.piyushdoorwar.ahaarly.core.time.EntryTime
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.serialization.json.Json

/** CF-22: the opening amount of an unsaved Select food card. It leaves with the card (saved, discarded or removed). */
internal const val CHOSEN_AMOUNT = "chosen_amount"
internal fun chosenAmountId(entryId: String) = "chosen-amount:$entryId"

/** DH-36, CF-24b: a linked drink switched Off on an unsaved card, kept so it can be switched On again. It leaves with the card. */
internal const val HYDRATION_OFF = "hydration_off"
internal fun hydrationOffId(entryId: String) = "hydration-off:$entryId"

/** The drink as it would be if it were On now. */
internal fun ChatActionRow.switchedOffDrink(): DrinkEntry? =
    if (type == HYDRATION_OFF) runCatching { Json.decodeFromString<DrinkEntry>(payload) }.getOrNull() else null

private fun ChatActionRow.chosenAmount(): ChosenAmount? =
    if (type == CHOSEN_AMOUNT) runCatching { Json.decodeFromString<ChosenAmount>(payload) }.getOrNull() else null

/** CF-20: the reply of a Select food turn, of any app version. A reply from Claude never is one. */
internal fun ChatMessage.isSelectFoodReply(): Boolean =
    isLocalChosenFoodReply() && ai_model == null && ChosenFood.doneLine(text) == ChosenFood.SAVED_REPLY

/** CF-22: the stored opening amount; a card that was never changed, or has none, opened with the amount it shows. */
internal fun FoodEntry.chosenAmount(stored: ChatActionRow?): ChosenAmount {
    val values = foodItem().allValues()
    return stored?.chosenAmount()?.takeIf {
        it.quantity > 0 && it.scale > 0 && (!ChosenAmount.sameUnit(it.unit ?: unit, unit) || ChosenAmount.close(it.shownQuantity, quantity))
    }?.let { it.copy(unit = it.unit ?: unit).withValues(values) } ?: ChosenAmount(quantity, values, unit = unit)
}

internal fun FoodEntry.withAmount(amount: ChosenAmount, now: Long): FoodEntry {
    val values = amount.shownValues
    return copy(quantity = amount.shownQuantity, unit = amount.unit ?: unit, kcal = values.getValue("kcal"), protein_g = values.getValue("protein_g"),
        carbs_g = values.getValue("carbs_g"), fat_g = values.getValue("fat_g"), fiber_g = values["fiber_g"],
        nutrients = Json.encodeToString(values.filterKeys { NutrientCatalog[it]?.core == false }), updated_at = now)
}

/** An unsaved entry of a saved or scanned food, or null when the food or the amount cannot be logged. */
internal fun savedFoodEntry(food: MyFood, savedId: String?, day: LocalDate, amount: Double, unit: String,
    meal: MealType, time: LocalTime?, now: ZonedDateTime): FoodEntry? {
    if (food.issues().isNotEmpty()) return null
    val values = food.scale(amount, unit) ?: return null
    val eaten = EntryTime.resolve(day, time, meal, now.toInstant(), now.zone)
    val at = now.toInstant().toEpochMilli()
    return FoodEntry(id = RecordIds.new(), date = day.toString(), eaten_at = eaten.toInstant().toEpochMilli(),
        eaten_at_offset = eaten.offset.totalSeconds, meal_type = meal.key, name = requireNotNull(food.name), brand = food.brand,
        quantity = amount, unit = unit, kcal = values.getValue("kcal"), protein_g = values.getValue("protein_g"),
        carbs_g = values.getValue("carbs_g"), fat_g = values.getValue("fat_g"), fiber_g = values["fiber_g"],
        nutrients = Json.encodeToString(values.filterKeys { NutrientCatalog[it]?.core == false }),
        confidence = "high", note = null, source = if (savedId != null) "my_food" else "barcode", proposal_message_id = null,
        my_food_id = savedId, created_at = at, updated_at = at, product_size = food.size,
        ingredients = food.ingredients ?: "".takeIf { food.isPackaged })
}
