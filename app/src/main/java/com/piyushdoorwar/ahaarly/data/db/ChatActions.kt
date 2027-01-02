package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.chat.ActionDetails
import com.piyushdoorwar.ahaarly.core.chat.EntryTarget
import com.piyushdoorwar.ahaarly.core.chat.RequestedAction
import com.piyushdoorwar.ahaarly.core.chat.SavedFoodCardMatch
import com.piyushdoorwar.ahaarly.core.chat.matchSavedFoodCard
import com.piyushdoorwar.ahaarly.core.model.SavedFoodEvidence
import com.piyushdoorwar.ahaarly.core.model.savedFoodSelectionProblem
import com.piyushdoorwar.ahaarly.core.chat.SkillValidation
import com.piyushdoorwar.ahaarly.core.chat.validateDeleteTarget
import com.piyushdoorwar.ahaarly.core.chat.validateDrinkChange
import com.piyushdoorwar.ahaarly.core.chat.validateScreen
import com.piyushdoorwar.ahaarly.core.chat.skillScreenLabels
import com.piyushdoorwar.ahaarly.core.format.Numbers
import com.piyushdoorwar.ahaarly.core.model.displayAmount
import com.piyushdoorwar.ahaarly.core.model.folded
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.model.ServingMeasure
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.serialization.json.Json

class ChatActions(private val dao: DayDao, private val drinks: DrinkDao) {
    internal suspend fun resolve(request: RequestedAction, history: List<ChatMessage>, messageId: String, foodDay: LocalDate,
        library: List<FoodReference> = emptyList(), evidence: List<SavedFoodEvidence> = emptyList(),
        targets: AttachedTargets = AttachedTargets(), latestDay: LocalDate = foodDay): ChatActionRow {
        if (request.type == "add_avoided_food") {
            val name = request.name?.trim()
            val valid = name != null && name.isNotBlank() && name.length <= 40
            val details = if (valid) ActionDetails("Add to foods you avoid?", text = name)
                else ActionDetails("Which food?", "Provide a food name of 1 to 40 characters.")
            return ChatActionRow(messageId, messageId, if (valid) request.type else "unresolved",
                Json.encodeToString(details), if (valid) "ready" else "unavailable")
        }
        if (request.type == "show_food") {
            val matched = matchSavedFoodCard(request.query, library)
            val details = when (matched) {
                is SavedFoodCardMatch.Found -> {
                    val ref = matched.ref
                    val problem = savedFoodSelectionProblem(ref.food.name.orEmpty(), ref.id, library, evidence)
                    if (problem != null) ActionDetails("Which saved food?", problem)
                    else ActionDetails("Saved food", targets = listOf(EntryTarget(ref.id, ref.food.label)), savedFood = ref.food)
                }
                is SavedFoodCardMatch.Rejected -> ActionDetails("Which saved food?", matched.reason)
            }
            return ChatActionRow(messageId, messageId, if (details.savedFood == null) "unresolved" else "show_food",
                Json.encodeToString(details), if (details.savedFood == null) "unavailable" else "shown")
        }
        val date = request.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: foodDay
        // SK-28: the tool call is the request; a copy action means copy.
        val explicitCopy = request.type.startsWith("copy")
        val dateInvalid = date > latestDay || (request.date != null && date.toString() != request.date)
        var rejection: String? = null
        val details = if (dateInvalid) null else when (request.type) {
            "show_log", "copy_log" -> {
                val entries = dao.entries(date.toString()).filter(FoodEntry::isLogged)
                ActionDetails("Food log · $date", summarizeLog(entries), date.toString(),
                    targets = if (request.type == "show_log") entries.map {
                        EntryTarget(it.id, it.summary(), item = it.foodItem().recordName)
                    } else emptyList(), explicitCopy = explicitCopy,
                    logTotal = if (request.type == "show_log" && entries.isNotEmpty()) summarizeLog(entries).substringAfterLast("\n\n") else null,
                    // SK-67: Ahaarly's own drinks only, the DH-11 total.
                    fluids = if (request.type == "show_log") drinks.loggedOn(date.toString()).sumOf(DrinkEntry::volumeMl).takeIf { it > 0 }
                        ?.let { String.format(java.util.Locale.US, "Fluids %,d mL", Math.round(it)) } else null)
            }
            "copy_message" -> {
                val earlier = history.dropLast(1)
                val query = folded(request.query.orEmpty())
                val input = folded(history.lastOrNull()?.text.orEmpty())
                val ownMessage = Regex("\\b(?:what i (?:sent|said|wrote)|my (?:last )?message)\\b").containsMatchIn(input)
                val message = when {
                    request.message_id != null -> earlier.firstOrNull { it.id == request.message_id }
                    query.isNotEmpty() -> earlier.filter { folded(it.text.orEmpty()).contains(query) }.singleOrNull()
                    ownMessage -> earlier.lastOrNull { it.role == "user" }
                    else -> earlier.lastOrNull { it.role == "assistant" }
                }
                val body = message?.ownWords() ?: message?.let { dao.proposalEntries(it.id).joinToString("\n\n", transform = FoodEntry::copyText) }
                body?.takeIf(String::isNotBlank)?.let { ActionDetails("Copy message", it, explicitCopy = explicitCopy) }
            }
            "edit_drink" -> resolveDrinkEdit(request, history, foodDay, latestDay) { rejection = it }
            "copy_entry", "delete_entry", "save_food" -> resolveEntry(request, history, date, explicitCopy, targets) { rejection = it }
            // SK-21: a known screen opens without review; food log and drinks keep the requested day.
            "open_screen" -> when (val result = validateScreen(request.screen)) {
                is SkillValidation.Valid -> ActionDetails("Opened ${result.payload}",
                    date = date.toString().takeIf { request.screen in setOf("food_log", "drinks") }, screen = request.screen)
                is SkillValidation.Invalid -> { rejection = result.errors.joinToString("; ") { it.readable() }; null }
            }
            else -> null
        }
        return if (details == null) {
            ChatActionRow(messageId, messageId, "unresolved",
                Json.encodeToString(ActionDetails("Which item did you mean?", rejection ?: "Specify the food, date or meal and try again.")), "unavailable")
        } else {
            ChatActionRow(messageId, messageId, request.type, Json.encodeToString(details))
        }
    }

    private suspend fun resolveEntry(
        request: RequestedAction, history: List<ChatMessage>, date: LocalDate, explicitCopy: Boolean,
        targets: AttachedTargets, onRejected: (String) -> Unit,
    ): ActionDetails? {
        val recent = history.asReversed().filter { it.role == "assistant" }.take(4)
        val fromChat = recent.map { dao.proposalEntries(it.id) }
        val allowProposal = request.type == "save_food"
        val candidates = (dao.entries(date.toString()) + fromChat.flatten().filter {
            request.date == null || it.date == date.toString()
        }).distinctBy { it.id }.filter { it.isLogged() || (allowProposal && it.status == "proposed") }
        // SK-68: a removal can also name a drink, by its ID, its name or as the last thing logged here.
        val chatDrinks = if (request.type == "delete_entry") recent.map { message ->
            drinks.proposal(message.id).filter { it.isLoggedDrink() && (request.date == null || it.date == date.toString()) }
        } else emptyList()
        val latestDrinks = chatDrinks.indexOfFirst { it.isNotEmpty() }.takeIf { it >= 0 }?.takeIf { index ->
            fromChat.take(index + 1).none { rows -> rows.any { row -> candidates.any { it.id == row.id } } }
        }?.let(chatDrinks::get).orEmpty()
        val query = folded(request.query.orEmpty())
        fun named(row: FoodEntry) = folded("${row.name} ${row.brand.orEmpty()} ${row.product_size.orEmpty()}").contains(query)
        // SK-70: without an ID, the request is about the entries I attached, whatever was logged since.
        val attached = if (request.entry_id != null) emptyList() else dao.attachedEntries(targets.attached.toList()).filter(::named)
        val chosen = when {
            attached.isNotEmpty() -> attached
            request.entry_id != null -> candidates.filter { it.id == request.entry_id }.ifEmpty {
                // SK-20: an ID from a get_food_log result can be of any earlier day.
                listOfNotNull(dao.entry(request.entry_id)?.takeIf { request.date == null && it.isLogged() })
            }
            query.isNotBlank() -> candidates.filter(::named).let { rows -> rows.filter { it.id in targets.chosen }.ifEmpty { rows } }
            latestDrinks.isNotEmpty() -> emptyList()
            else -> {
                val last = fromChat.firstOrNull { rows -> rows.any { row -> candidates.any { it.id == row.id } } }.orEmpty()
                val latest = last.filter { row -> candidates.any { it.id == row.id } }
                latest.ifEmpty { candidates }
            }
        }
        if (request.type == "delete_entry") {
            fun target(row: FoodEntry) = EntryTarget(row.id, "${row.summary()} · ${row.date} · ${row.meal_type}")
            val day = drinks.loggedOn(date.toString())
            val chosenDrinks = when {
                attached.isNotEmpty() -> emptyList()
                request.entry_id != null -> listOfNotNull(drinks.entry(request.entry_id)?.takeIf(DrinkEntry::isLoggedDrink))
                query.isNotBlank() -> (day + chatDrinks.flatten()).distinctBy(DrinkEntry::id).filter { folded(it.label).contains(query) }
                else -> latestDrinks
            }.filter { row -> chosen.none { it.id == row.foodEntryId } } // Removing a food removes its drink too.
            if (targets.attached.isNotEmpty() && (chosen.any { it.id !in targets.attached } ||
                    chosenDrinks.any { it.foodEntryId !in targets.attached })) {
                onRejected("delete_entry.entry_id: the user attached ${targets.attached.joinToString()} to this message; " +
                    "remove one of them, or ask with ask_choice if the message clearly means something else")
                return null
            }
            val result = validateDeleteTarget(chosen.map(::target) + chosenDrinks.map(DrinkEntry::target),
                candidates.map(::target) + day.map(DrinkEntry::target))
            if (result is SkillValidation.Invalid) {
                onRejected(result.errors.joinToString("; ") { it.readable() })
                return null
            }
            chosenDrinks.singleOrNull()?.let {
                return ActionDetails("Remove from drink log and Health Connect", targets = listOf(it.target()), explicitCopy = explicitCopy)
            }
        }
        if (chosen.isEmpty()) return null
        if (allowProposal && chosen.any { it.asMyFood().issues().isNotEmpty() }) return null
        val title = when (request.type) {
            "save_food" -> "Save to My Foods"
            "delete_entry" -> "Remove from food log and Health Connect"
            else -> "Copy food entry"
        }
        return ActionDetails(title,
            text = if (request.type == "copy_entry") chosen.singleOrNull()?.copyText() else null,
            targets = chosen.map {
                val time = Instant.ofEpochMilli(it.eaten_at).atOffset(ZoneOffset.ofTotalSeconds(it.eaten_at_offset)).format(clock)
                val item = it.foodItem()
                EntryTarget(it.id, "${item.recordName} · ${it.date} $time · ${it.meal_type}",
                    item = if (request.type == "delete_entry") "${item.recordName} · ${Numbers.withUnit(it.quantity, it.unit)}"
                        else item.recordName,
                    meal = item.mealType.label, energy = Numbers.withUnit(it.kcal, "kcal"))
            },
            explicitCopy = explicitCopy)
    }

    /** SK-68: finds the drink as SK-20 finds an entry; the editor over the chat is the review (DH-46). */
    private suspend fun resolveDrinkEdit(request: RequestedAction, history: List<ChatMessage>, foodDay: LocalDate, latestDay: LocalDate,
        onRejected: (String) -> Unit): ActionDetails? {
        val fromChat = history.asReversed().filter { it.role == "assistant" }.take(4)
            .map { drinks.proposal(it.id).filter(DrinkEntry::isLoggedDrink) }
        val candidates = (drinks.loggedOn(request.date ?: foodDay.toString()) + fromChat.flatten()).distinctBy(DrinkEntry::id)
        val query = folded(request.query.orEmpty())
        val chosen = when {
            request.entry_id != null -> listOfNotNull(drinks.entry(request.entry_id)?.takeIf(DrinkEntry::isLoggedDrink))
            query.isNotBlank() -> candidates.filter { folded(it.label).contains(query) }
            else -> fromChat.firstOrNull { it.isNotEmpty() } ?: candidates
        }
        val target = validateDeleteTarget(chosen.map(DrinkEntry::target), candidates.map(DrinkEntry::target), request.type, "drink")
        if (target is SkillValidation.Invalid) {
            onRejected(target.errors.joinToString("; ") { it.readable() })
            return null
        }
        val row = chosen.single()
        val at = row.loggedAt()
        return when (val change = validateDrinkChange(request.volume_ml, request.food_date, request.consumed_at_local,
            row.foodEntryId != null, latestDay, row.volumeMl, LocalDate.parse(row.date), at)) {
            is SkillValidation.Invalid -> { onRejected(change.errors.joinToString("; ") { it.readable() }); null }
            is SkillValidation.Valid -> ActionDetails("Edit drink", targets = listOf(row.target()), drinkChange = change.payload)
        }
    }

    suspend fun suggest(chatId: String, entries: List<FoodEntry>, existing: List<FoodReference>) {
        val candidates = entries.filter { it.source != "my_food" && it.proposal_message_id != null }
        if (candidates.isEmpty()) return
        val savedLabels = existing.mapTo(mutableSetOf()) { folded(it.food.label) }
        val loggedNames = if (candidates.any { it.brand.isNullOrBlank() }) dao.loggedFoodNames() else emptyList()
        candidates.forEach { entry ->
            val food = entry.asMyFood()
            if (!food.eligibleForSuggestion(savedLabels, loggedNames)) return@forEach
            val id = "suggest:" + UUID.nameUUIDFromBytes("$chatId/${folded(food.label)}".encodeToByteArray())
            dao.insertAction(ChatActionRow(id, requireNotNull(entry.proposal_message_id), "suggest_food",
                Json.encodeToString(ActionDetails("Save ${entry.name} to My Foods?",
                    targets = listOf(EntryTarget(entry.id, entry.foodItem().recordName)))), "offered"))
        }
    }
}

internal const val TURN_STEPS = "turn_steps"
internal const val ADD_SERVING_EQUIVALENT = "add_serving_equivalent"

internal data class ServingEquivalentOffer(val foodId: String, val measure: ServingMeasure) {
    val label get() = "Add a ${measure.label} to the saved food"

    fun action(messageId: String) = ChatActionRow("equivalent:$messageId:$foodId:${measure.name}", messageId,
        ADD_SERVING_EQUIVALENT, Json.encodeToString(ActionDetails(label, targets = listOf(EntryTarget(foodId, measure.name)))), "offered")
}

internal fun ChatActionRow.servingEquivalentOffer(): ServingEquivalentOffer? = if (type == ADD_SERVING_EQUIVALENT) runCatching {
    val target = Json.decodeFromString<ActionDetails>(payload).targets.single()
    ServingEquivalentOffer(target.id, ServingMeasure.valueOf(target.label))
}.getOrNull() else null

/** MF-11: a recognizable brand or three approved logs, including the current one. */
internal fun MyFood.eligibleForSuggestion(savedLabels: Set<String>, loggedNames: List<LoggedFoodName>): Boolean {
    if (folded(label) in savedLabels || issues().isNotEmpty()) return false
    if (!brand.isNullOrBlank()) return true
    val key = folded(name.orEmpty())
    return loggedNames.sumOf { if (folded(it.name) == key) it.count else 0 } >= 3
}

private val clock = DateTimeFormatter.ofPattern("HH:mm")

private fun DrinkEntry.loggedAt() = Instant.ofEpochMilli(consumedAt).atOffset(ZoneOffset.ofTotalSeconds(offsetSeconds)).toLocalTime()

/** SK-68: a drink named the same way in the question, the review and the outcome. */
internal fun DrinkEntry.target() = EntryTarget(id, "$label · ${Numbers.withUnit(volumeMl, "mL")} · $date ${loggedAt().format(clock)}",
    item = "$label · ${Numbers.withUnit(volumeMl, "mL")}", drink = true)

/** SK-21: the screens Claude may open, with the names shown in chat. */
val screenLabels = skillScreenLabels

fun FoodEntry.isLogged() = status in setOf("confirmed", "sync_failed", "synced")

fun FoodEntry.summary(): String =
    "${foodItem().recordName} · ${displayAmount(quantity, unit)} $unit · ${displayAmount(kcal, "kcal")} kcal"

fun FoodEntry.copyText(): String {
    val values = foodItem().allValues()
    return buildString {
        append(summary()).append(" · ").append(date).append(" · ").append(meal_type)
        NutrientCatalog.all.filter { it.key != "kcal" }.forEach { nutrient ->
            values[nutrient.key]?.let { append("\n${nutrient.label}: ${displayAmount(it, nutrient.unit.symbol)} ${nutrient.unit.symbol}") }
        }
    }
}

private fun summarizeLog(entries: List<FoodEntry>): String {
    if (entries.isEmpty()) return "No foods logged for this day."
    val totals = "Total: ${displayAmount(entries.sumOf { it.kcal }, "kcal")} kcal, " +
        "${displayAmount(entries.sumOf { it.protein_g }, "g")} g protein, " +
        "${displayAmount(entries.sumOf { it.carbs_g }, "g")} g carbs, ${displayAmount(entries.sumOf { it.fat_g }, "g")} g fat"
    return entries.joinToString("\n") { it.summary() } + "\n\n" + totals
}
