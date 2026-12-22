package com.piyushdoorwar.ahaarly.core.dashboard

import com.piyushdoorwar.ahaarly.core.format.Numbers
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/** DH-46: what a drink was when it was saved from the Add drink sheet. */
data class DrinkTurnSnapshot(val label: String, val volumeMl: Double, val date: String)

/** DH-46..48: a drink saved in the Add drink sheet is a local chat turn with no AI call. */
object DrinkTurn {
    /** Marks the stored local reply; it is part of the message, so backup and sync keep the link. */
    const val TOOL_ID_PREFIX = "toolu_local_drink_"
    private val clock = DateTimeFormatter.ofPattern("HH:mm")
    private val day = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

    /**
     * DH-46: the time the user chose, or null when it is now: the minute of saving or the minute the
     * sheet [opened]. An earlier day always has a chosen time.
     */
    fun chosenTime(typed: LocalTime?, drinkDay: LocalDate, today: LocalDate, now: LocalTime,
        opened: LocalTime = now): LocalTime? = typed?.takeIf { time ->
        drinkDay != today || listOf(now, opened).none { it.hour == time.hour && it.minute == time.minute }
    }

    fun text(label: String, volumeMl: Double, chosenTime: LocalTime?): String =
        "${Numbers.withUnit(volumeMl, "mL")} $label" + chosenTime?.let { " at ${it.format(clock)}" }.orEmpty()

    /** DH-46: the date the item line adds when the drink's food day is not the chat's day. */
    fun otherDay(drinkDate: String, chatDay: LocalDate): String? =
        LocalDate.parse(drinkDate).takeIf { it != chatDay }?.format(day)

    /** The drink recorded in a drink turn's stored reply, or null for any other reply. */
    fun snapshot(apiContent: String): DrinkTurnSnapshot? = runCatching {
        val call = (Json.parseToJsonElement(apiContent) as JsonArray).filterIsInstance<JsonObject>()
            .single { it.text("id")?.startsWith(TOOL_ID_PREFIX) == true }
        val drink = ((call["input"] as JsonObject)["drinks"] as JsonArray).single() as JsonObject
        DrinkTurnSnapshot(requireNotNull(drink.text("name")),
            requireNotNull((drink["volume_ml"] as JsonPrimitive).doubleOrNull), requireNotNull(drink.text("food_date")))
    }.getOrNull()

    /** The tool input a later request carries as history (DH-47). */
    fun input(label: String, plainWater: Boolean, volumeMl: Double, date: String): JsonObject = buildJsonObject {
        put("items", JsonArray(emptyList()))
        put("drinks", JsonArray(listOf(buildJsonObject {
            put("name", label); put("plain_water", plainWater); put("volume_ml", volumeMl); put("food_date", date)
        })))
    }

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
}
