package com.piyushdoorwar.ahaarly.ui.plan

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.claude.claudeFailure
import com.piyushdoorwar.ahaarly.core.chat.MealPlanning
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.core.chat.SkillValidation
import com.piyushdoorwar.ahaarly.core.plan.FixedMealPlan
import com.piyushdoorwar.ahaarly.core.plan.FixedMealPlanning
import com.piyushdoorwar.ahaarly.core.plan.MealSlots
import com.piyushdoorwar.ahaarly.core.plan.PlannerMessage
import com.piyushdoorwar.ahaarly.core.plan.PlannerPrompt
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.MealPlanningContext
import com.piyushdoorwar.ahaarly.data.db.PlanMealState
import com.piyushdoorwar.ahaarly.data.db.recordUsage
import com.piyushdoorwar.ahaarly.data.db.fixedPlanStates
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal data class PlanReviewTarget(val chatId: String, val messageId: String)

internal data class MealPlanUi(
    val busy: Boolean = false,
    val error: String? = null,
    /** MP-64: slots Claude changed in the last turn, shown with an Updated mark. */
    val updated: Set<String> = emptySet(),
    val notice: String? = null,
    val review: PlanReviewTarget? = null,
    val adding: Boolean = false,
)

/** MP-60..66: one fixed plan edited by a small planner chat, plus Add to today's log without AI. */
internal class MealPlanViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val dao = container.database.dayDao()
    private val store = container.mealPlanStore
    private val _ui = MutableStateFlow(MealPlanUi())
    val ui: StateFlow<MealPlanUi> = _ui.asStateFlow()
    private var lastRequest: String? = null

    val plan = store.plan.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FixedMealPlan())
    val settings = container.settings.values.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** MP-66: derived from linked rows, so deleting the saved entries clears Logged. */
    val slotStates: StateFlow<Map<String, PlanMealState>> =
        fixedPlanStates(dao, container.settings.values).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    fun ask(text: String) {
        val request = text.trim().take(600)
        if (request.isEmpty() || _ui.value.busy || _ui.value.adding) return
        viewModelScope.launch {
            store.update { it.withChat(it.chat + PlannerMessage("user", request)) }
            run(request)
        }
    }

    fun retry() {
        val request = lastRequest ?: return
        if (!_ui.value.busy && !_ui.value.adding) viewModelScope.launch { run(request) }
    }

    private suspend fun run(request: String) {
        lastRequest = request
        _ui.update { it.copy(busy = true, error = null, updated = emptySet(), notice = null) }
        var sessionToken: String? = null
        try {
            val session = container.sessions.useSaved()
            sessionToken = session
            if (session == null) { fail("Sign in again to plan meals."); return }
            val settings = container.settings.values.first()
            val zone = ZoneId.systemDefault()
            val now = ZonedDateTime.now(zone)
            val chosen = MealSlots.chosen(settings.aboutMe.foodPreferences.mealSlots)
            val current = store.current()
            val digest = MealPlanningContext(dao, container.health)
                .digest(settings, DayBoundary.dayOf(now.toInstant(), zone), zone, now.toInstant()).text()
            val prompt = PlannerPrompt.userTurn(now, settings.aboutMe.foodPreferences, chosen, current, digest,
                current.chat.dropLast(1), request)
            val route = ModelRouting.chat(newPhotos = false)
            val reply = container.claude.plan(session, route, PlannerPrompt.system, prompt, dao.recordUsage("chat", route))
            val blocks = reply.blocks.map { it.jsonObject }
            val text = blocks.filter { it.type() == "text" }.joinToString(" ") { it["text"]?.jsonPrimitive?.content.orEmpty() }.trim()
            val call = blocks.firstOrNull { it.type() == "tool_use" && it["name"]?.jsonPrimitive?.content == MealPlanning.PLAN_TOOL }
            if (call == null) {
                // A question, or nothing usable: the table stays as it was.
                if (text.isEmpty()) fail(ReplyFailure.message(ReplyFailure.fromStop(reply.stopReason)))
                else store.update { it.withChat(it.chat + PlannerMessage("assistant", text.take(400))) }
                return
            }
            val change = when (val parsed = FixedMealPlanning.parse((call["input"] ?: JsonObject(emptyMap())).toString())) {
                is SkillValidation.Valid -> parsed.payload
                is SkillValidation.Invalid -> { fail("Couldn't apply that plan. Try asking again."); return }
            }
            val today = DayBoundary.dayOf(now.toInstant(), zone)
            when (val applied = FixedMealPlanning.apply(change, current, chosen, today,
                settings.aboutMe.foodPreferences, settings.aboutMe.calorieTarget)) {
                is SkillValidation.Invalid ->
                    fail("That plan didn't fit your profile: " + applied.errors.first().reason + ". Try asking differently.")
                is SkillValidation.Valid -> {
                    val reply2 = text.ifEmpty { "Updated your plan." }.take(400)
                    store.update { applied.payload.withChat(it.chat + PlannerMessage("assistant", reply2)) }
                    _ui.update { it.copy(updated = change.meals.map { m -> m.slot }.toSet()) }
                    lastRequest = null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = claudeFailure(e)
            val status = failure.httpStatus
            if (status != null && sessionToken != null) container.reportUnauthorizedSession(status, sessionToken)
            if (ReplyFailure.needsCredits(failure.reason)) container.requestInsufficientCreditsPrompt()
            fail(ReplyFailure.message(failure.reason))
        } finally {
            container.requestCreditsRefresh()
            _ui.update { it.copy(busy = false) }
        }
    }

    private fun fail(message: String) = _ui.update { it.copy(error = message) }
    private fun JsonObject.type() = this["type"]?.jsonPrimitive?.content

    fun clearPlan() {
        if (_ui.value.busy || _ui.value.adding) return
        viewModelScope.launch {
            store.update { it.cleared() }
            _ui.update { it.copy(updated = emptySet(), error = null, notice = "Plan cleared") }
        }
    }

    /** MP-65: no Claude call; a message and an editable proposal are added to today's chat. */
    fun addToLog(slot: String) {
        if (_ui.value.busy || _ui.value.adding || slotStates.value[slot] != PlanMealState.AVAILABLE) return
        _ui.update { it.copy(adding = true, notice = null, review = null) }
        viewModelScope.launch {
            try {
                val meal = store.current().meal(slot) ?: return@launch
                val now = ZonedDateTime.now()
                val message = container.chat.addPlannedMeal(slot, meal, container.settings.values.first(), now)
                val day = DayBoundary.dayOf(now.toInstant(), now.zone)
                _ui.update { it.copy(
                    review = message?.let { id -> PlanReviewTarget("day:$day", id) },
                    notice = if (message == null) "This meal already has a review or is logged." else "Added to today's chat. Review and save."
                ) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { _ui.update { it.copy(notice = "Couldn't add the meal. Try again.") } }
            finally { _ui.update { it.copy(adding = false) } }
        }
    }

    /** MP-76: portion text and amount, no Claude call and no credits. */
    fun editItem(slot: String, index: Int, portion: String, scale: Double) {
        if (_ui.value.busy || _ui.value.adding) return
        viewModelScope.launch { store.update { it.editItem(slot, index, portion, scale) }; _ui.update { it.copy(updated = emptySet(), notice = null) } }
    }

    fun removeItem(slot: String, index: Int) {
        if (_ui.value.busy || _ui.value.adding) return
        viewModelScope.launch { store.update { it.removeItem(slot, index) }; _ui.update { it.copy(updated = emptySet(), notice = null) } }
    }

    /** MP-77: restore the plan before the last change. */
    fun undo() {
        if (_ui.value.busy || _ui.value.adding) return
        viewModelScope.launch { store.update { it.undone() }; _ui.update { it.copy(updated = emptySet(), error = null, notice = "Last change undone") } }
    }

    /** MP-78: every available planned meal in one transaction, each with its own review. */
    fun addAllToLog(chosen: List<String>) {
        if (_ui.value.busy || _ui.value.adding) return
        val slots = chosen.filter { slotStates.value[it] == PlanMealState.AVAILABLE }
        if (slots.size < 2) return
        _ui.update { it.copy(adding = true, notice = null, review = null) }
        viewModelScope.launch {
            try {
                val plan = store.current()
                val meals = slots.mapNotNull { id -> plan.meal(id)?.let { id to it } }
                val now = ZonedDateTime.now()
                val ids = container.chat.addPlannedMeals(meals, container.settings.values.first(), now)
                val day = DayBoundary.dayOf(now.toInstant(), now.zone)
                _ui.update { it.copy(
                    review = ids.firstOrNull()?.let { id -> PlanReviewTarget("day:$day", id) },
                    notice = if (ids.isEmpty()) "These meals already have a review or are logged."
                    else "Added ${ids.size} meals to today's chat. Review and save each."
                ) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { _ui.update { it.copy(notice = "Couldn't add the meals. Nothing was added. Try again.") } }
            finally { _ui.update { it.copy(adding = false) } }
        }
    }

    fun noticeShown() = _ui.update { it.copy(notice = null, review = null) }
}
