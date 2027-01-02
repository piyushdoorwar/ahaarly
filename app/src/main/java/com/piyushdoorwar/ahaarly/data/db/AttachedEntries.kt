package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.chat.ChangeReply
import com.piyushdoorwar.ahaarly.core.chat.RequestPlan
import com.piyushdoorwar.ahaarly.core.chat.SentChange
import com.piyushdoorwar.ahaarly.core.chat.SkillIssue
import com.piyushdoorwar.ahaarly.core.proposal.DrinkProposal
import com.piyushdoorwar.ahaarly.core.proposal.EstimatedFood
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** FU-10: every attached entry left the log before the message could go. */
internal class AttachedEntriesGone : IllegalStateException("The attached entries are no longer logged.")

/** SK-51, FU-09: a logged entry as Claude reads it. */
internal fun loggedItem(entry: FoodEntry, extra: JsonObjectBuilder.() -> Unit = {}): JsonObject {
    val food = entry.foodItem()
    return buildJsonObject {
        put("entry_id", entry.editOriginal()?.id ?: entry.id)
        extra()
        put("name", food.name)
        put("quantity", food.quantity)
        put("unit", food.unit)
        put("meal_type", food.mealType.key)
        put("eaten_at", food.eatenAt.atOffset(food.eatenAtOffset).toString())
        put("food_date", entry.date)
        entry.brand?.let { put("brand", it) }
        entry.product_size?.let { put("product_size", it) }
        entry.note?.let { put("note", it) }
        food.allValues().forEach { (key, value) -> put(key, value) }
    }
}

/** FU-09: the attached entries still logged, in the order they were attached. */
internal suspend fun DayDao.attachedEntries(ids: List<String>): List<FoodEntry> =
    ids.distinct().mapNotNull { entry(it)?.takeIf(FoodEntry::isLogged) }

internal suspend fun attachedItems(rows: List<FoodEntry>, drinks: DrinkDao): List<JsonObject> = rows.map { row ->
    val drink = drinks.linked(row.id)?.takeIf(DrinkEntry::isLoggedDrink)
    loggedItem(row) { drink?.let { put("linked_drink_ml", it.volumeMl) } }
}

internal fun ChatMessage.sentChange(): SentChange? = if (role == "user") ChangeReply.sent(api_content) else null

/** FU-09, FU-12: the title above my words, also for a message from before the strip. */
internal fun ChatMessage.shownChange(): SentChange? = sentChange()
    ?: if (role == "user") ChangeReply.legacy(text)?.let { SentChange(it.change.title, it.change.ids) } else null

/** FU-12: my own words, without the entry reference an older message carries. */
internal fun ChatMessage.ownWords(): String? {
    val older = if (role == "user" && sentChange() == null) ChangeReply.legacy(text) else null
    return if (older == null) text else older.words.ifBlank { null }
}

/** SK-70: the entries the newest message attached, and those that still count as chosen. */
internal data class AttachedTargets(val attached: Set<String> = emptySet(), val chosen: Set<String> = emptySet()) {
    companion object {
        fun of(history: List<ChatMessage>): AttachedTargets {
            val mine = history.lastOrNull()?.takeIf(ChatMessage::isSentByMe) ?: return AttachedTargets()
            val own = mine.sentChange()?.ids.orEmpty().toSet()
            val earlier = history.dropLast(1)
            val before = earlier.indexOfLast(ChatMessage::isSentByMe)
            // The answer to Claude's question is still about the entry I attached when I asked for the change.
            val onlyAsked = before >= 0 && earlier.drop(before + 1).filter { it.role == "assistant" }.let { replies ->
                replies.isNotEmpty() && replies.none { reply ->
                    runCatching { Json.decodeFromString<JsonArray>(reply.api_content) }.getOrNull().orEmpty().any {
                        it.jsonObject.isProposal() || it.jsonObject.isTool(RequestPlan.APP_ACTION_TOOL)
                    }
                }
            }
            val carried = if (onlyAsked) earlier[before].sentChange()?.ids.orEmpty() else emptyList()
            return AttachedTargets(own, own + carried)
        }
    }
}

/** SK-70: a proposal on a message with attached entries has to touch one of them. */
internal fun attachedTargetIssue(targets: AttachedTargets, items: List<EstimatedFood>, drinks: List<DrinkProposal>): SkillIssue? {
    if (targets.attached.isEmpty() || items.isEmpty() && drinks.isEmpty()) return null
    if (items.any { it.replacesEntryId in targets.attached } || drinks.any { it.existing_food_id in targets.attached }) return null
    return SkillIssue("attached_entry_missed", "items", "the user attached ${targets.attached.joinToString()} to this message; " +
        "correct one of them with replaces_entry_id, or ask with ask_choice if the message clearly means something else")
}
