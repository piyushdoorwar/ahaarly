package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object RequestPlan {
    const val PROPOSAL_TOOL = "propose_food_entries"
    private val dateLabel = DateTimeFormatter.ofPattern("uuuu-MM-dd (EEE)", Locale.ENGLISH)
    private val timeLabel = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

    /** CL-05a: the schema is maintained by hand, with only the enum taken from the catalog. */
    fun toolSchema(template: String): String = template.replace(
        "\"__NUTRIENT_KEYS__\"",
        NutrientCatalog.extras.joinToString { JsonPrimitive(it.key).toString() },
    )

    private val instructions = """
        You are Ahaarly's food logging assistant. Help estimate what the user ate for the selected food day.
        Ask a short question when you cannot reasonably estimate the meal. When you can estimate it,
        call propose_food_entries. The user will review every item before it is saved.
        Never say you wrote or saved an item unless you received a confirmed tool result.
        Always fill kcal, protein_g, carbs_g, fat_g and fiber_g. Include optional nutrients when supported
        by a nutrition label, a supplied saved food or a reasonable estimate for a familiar food.
        An unknown optional value must be absent, not zero. Use the following units:
    """.trimIndent() + "\n" + NutrientCatalog.all.joinToString("\n") { "${it.key}: ${it.unit.symbol}" }

    /** CL-01: the profile block is the explicit breakpoint. My foods follow it. */
    fun system(profile: String = "", myFoods: String = ""): JsonArray = JsonArray(listOf(
        text(instructions),
        buildJsonObject {
            put("type", "text")
            put("text", "Profile and user notes:\n$profile")
            put("cache_control", buildJsonObject { put("type", "ephemeral") })
        },
        text("Relevant saved foods:\n$myFoods"),
    ))

    fun userText(day: LocalDate, now: ZonedDateTime, input: String): JsonObject =
        text("Date: ${day.format(dateLabel)}, now ${now.format(timeLabel)}\n$input".trimEnd())

    fun text(value: String): JsonObject = buildJsonObject {
        put("type", "text")
        put("text", value)
    }
}
