package com.piyushdoorwar.ahaarly.ui.plan

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.core.plan.PlannerRound
import com.piyushdoorwar.ahaarly.core.plan.PlannerReply
import com.piyushdoorwar.ahaarly.core.plan.PlannerOutcome
import com.piyushdoorwar.ahaarly.core.plan.PlannerContext
import com.piyushdoorwar.ahaarly.core.plan.LoggedToday
import com.piyushdoorwar.ahaarly.core.plan.DayTargets
import com.piyushdoorwar.ahaarly.claude.JsonObjectMessage
import com.piyushdoorwar.ahaarly.claude.claudeFailure
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.core.plan.FixedMealPlan
import com.piyushdoorwar.ahaarly.core.plan.MealSlots
import com.piyushdoorwar.ahaarly.core.plan.PlannerMessage
import com.piyushdoorwar.ahaarly.core.plan.PlannerPrompt
import com.piyushdoorwar.ahaarly.core.time.ChatDay
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.MealPlanningContext
import com.piyushdoorwar.ahaarly.data.db.PlanMealState
import com.piyushdoorwar.ahaarly.data.db.recordUsage
import com.piyushdoorwar.ahaarly.data.db.fixedPlanStates
import java.time.Instant
import java.time.LocalDate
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
import kotlinx.serialization.json.JsonArray

internal data class PlanReviewTarget(val chatId: String, val messageId: String)

/** LK-91: the line shown after an item is removed. */
internal fun removedNotice(name: String): String = "Removed ${name.trim().ifEmpty { "item" }}"

internal data class MealPlanUi(
    val busy: Boolean = false,
    val error: String? = null,
    /** MP-64: slots Claude changed in the last turn, shown with an Updated mark. */
    val updated: Set<String> = emptySet(),
    val notice: String? = null,
    val review: PlanReviewTarget? = null,
    val adding: Boolean = false,
    /** LK-91: the notice after a removal offers Undo, which spends the MP-77 level. */
    val undoRemoval: Boolean = false,
    /** MP-81: the meal the last notice removed from Meals I plan, which its Undo puts back. */
    val undoStop: String? = null,
)

/** MP-82, MP-83: what the plan is checked against today. */
internal data class PlanDay(val day: LocalDate, val targets: DayTargets, val logged: LoggedToday)

/** MP-60..66: one fixed plan edited by a small planner chat, plus Add to today's log without AI. */
internal class MealPlanViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val dao = container.database.dayDao()
    private val store = container.mealPlanStore
    private val _ui = MutableStateFlow(MealPlanUi())
    val ui: StateFlow<MealPlanUi> = _ui.asStateFlow()
    private var lastRequest: String? = null
    private val _planDay = MutableStateFlow<PlanDay?>(null)
    /** MP-86: null until read; without it Fill the gap does not show. */
    val planDay: StateFlow<PlanDay?> = _planDay.asStateFlow()

    fun refreshDay() {
        viewModelScope.launch {
            try { _planDay.value = readDay(container.settings.values.first(), ZonedDateTime.now(ZoneId.systemDefault())).first }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { _planDay.value = null }
        }
    }

    /** Today's targets, what is logged, and the digest text the request sends. */
    private suspend fun readDay(settings: Settings, now: ZonedDateTime): Pair<PlanDay, String> {
        val day = DayBoundary.dayOf(now.toInstant(), now.zone)
        val digest = MealPlanningContext(dao, container.health).digest(settings, day, now.zone, now.toInstant())
        val today = digest.days.single { it.date == day }
        fun total(key: String) = if (today.food.isEmpty() && today.sourceComplete) 0.0 else today.completeTotal(key)
        val slots = dao.entries(day.toString()).filter(FoodEntry::isLogged).map { it.meal_type }.toSet()
        return PlanDay(day,
            DayTargets(settings.calorieTargetOn(day), settings.proteinTargetOn(day), settings.aboutMe.sex, // CG-19
                easing = (digest.threeDayNet ?: 0.0) > 500), // MP-30
            LoggedToday(slots, total("kcal"), total("protein_g"))) to digest.text()
    }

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
        _ui.update { it.copy(busy = true, error = null, updated = emptySet(), notice = null, undoRemoval = false, undoStop = null) }
        var sessionToken: String? = null
        try {
            val session = container.sessions.useSaved()
            sessionToken = session
            if (session == null) { fail("Sign in again to plan meals."); return }
            val settings = container.settings.values.first()
            val now = ZonedDateTime.now(ZoneId.systemDefault())
            val chosen = MealSlots.chosen(settings.aboutMe.foodPreferences.mealSlots)
            val current = store.current()
            val (planDay, digest) = readDay(settings, now)
            _planDay.value = planDay
            val today = planDay.day
            val prompt = PlannerPrompt.userTurn(now, settings.aboutMe.foodPreferences, chosen, current, digest,
                current.chat.dropLast(1), request, planDay.logged.slots)
            val route = ModelRouting.chat(newPhotos = false)
            val locked = planDay.logged.slots + slotStates.value.filterValues { it != PlanMealState.AVAILABLE }.keys
            val context = PlannerContext(current, chosen, today, settings.aboutMe.foodPreferences, planDay.targets,
                planDay.logged, locked, sendCalories = settings.claudeCalorieLine(today) != null,
                sendProtein = settings.claudeProteinLine(today) != null)
            val outcome = PlannerRound.run(context) { followUp ->
                val reply = container.claude.plan(session, route, PlannerPrompt.system, prompt,
                    followUp.map(::JsonObjectMessage), dao.recordUsage("chat", route))
                PlannerReply(JsonArray(reply.blocks), reply.stopReason)
            }
            when (outcome) {
                is PlannerOutcome.NoReply -> fail(ReplyFailure.message(ReplyFailure.fromStop(outcome.stopReason)))
                // A question, or nothing to apply: the table stays as it was.
                is PlannerOutcome.Said -> store.update { it.withChat(it.chat + PlannerMessage("assistant", outcome.text.take(400))) }
                is PlannerOutcome.Rejected -> fail(outcome.reason?.let { "That plan didn't fit your profile: $it. Try asking differently." }
                    ?: "Couldn't apply that plan. Try asking again.")
                is PlannerOutcome.Applied -> {
                    val said = outcome.text.ifEmpty { "Updated your plan." }.take(400)
                    store.update { latest ->
                        outcome.plan.copy(chat = latest.chat, declined = latest.declined, declinedOn = latest.declinedOn)
                            .withReply(said, outcome.skipped, today.toString())
                    }
                    _ui.update { it.copy(updated = outcome.changed) }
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

    /** MP-81: Just today removes the buttons and changes nothing else. */
    fun justToday(slot: String) {
        viewModelScope.launch { store.update { it.answered(slot, today().toString(), justToday = true) } }
    }

    /** MP-81: Profile changes only on this tap; no request and no credits. */
    fun stopPlanning(slot: String) {
        if (_ui.value.busy || _ui.value.adding) return
        viewModelScope.launch {
            val chosen = MealSlots.chosen(container.settings.values.first().aboutMe.foodPreferences.mealSlots)
            if (chosen.size <= 1 || slot !in chosen) return@launch
            container.settings.setMealSlots(chosen.toSet() - slot)
            store.update { it.answered(slot, today().toString(), justToday = false) }
            _ui.update { it.copy(updated = emptySet(), notice = "${MealSlots.label(slot)} removed from Meals I plan",
                undoRemoval = false, undoStop = slot) }
            refreshDay()
        }
    }

    fun undoStop() {
        val slot = _ui.value.undoStop ?: return
        viewModelScope.launch {
            val chosen = MealSlots.chosen(container.settings.values.first().aboutMe.foodPreferences.mealSlots)
            container.settings.setMealSlots(chosen.toSet() + slot)
            _ui.update { it.copy(notice = null, undoStop = null) }
            refreshDay()
        }
    }

    private fun today(): LocalDate = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault())

    fun clearPlan() {
        if (_ui.value.busy || _ui.value.adding) return
        viewModelScope.launch {
            store.update { it.cleared() }
            _ui.update { it.copy(updated = emptySet(), error = null, notice = "Plan cleared", undoRemoval = false, undoStop = null) }
        }
    }

    /** MP-65: no Claude call; a message and an editable proposal are added to today's chat. */
    fun addToLog(slot: String) {
        if (_ui.value.busy || _ui.value.adding || slotStates.value[slot] != PlanMealState.AVAILABLE) return
        _ui.update { it.copy(adding = true, notice = null, review = null, undoRemoval = false, undoStop = null) }
        viewModelScope.launch {
            try {
                val meal = store.current().meal(slot) ?: return@launch
                val now = ZonedDateTime.now()
                val message = container.chat.addPlannedMeal(slot, meal, container.settings.values.first(), now)
                val day = ChatDay.of(now)
                _ui.update { it.copy(
                    review = message?.let { id -> PlanReviewTarget("day:$day", id) },
                    notice = if (message == null) "This meal already has a review or is logged." else "Added to today's chat. Review and save."
                ) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { _ui.update { it.copy(notice = "Couldn't add the meal. Try again.", undoRemoval = false) } }
            finally { _ui.update { it.copy(adding = false) } }
        }
    }

    /** MP-76: portion text and amount, no Claude call and no credits. */
    fun editItem(slot: String, index: Int, portion: String, scale: Double) {
        if (_ui.value.busy || _ui.value.adding) return
        viewModelScope.launch { store.update { it.editItem(slot, index, portion, scale) }; _ui.update { it.copy(updated = emptySet(), notice = null, undoRemoval = false, undoStop = null) } }
    }

    fun removeItem(slot: String, index: Int, name: String) {
        if (_ui.value.busy || _ui.value.adding) return
        viewModelScope.launch {
            store.update { it.removeItem(slot, index) }
            _ui.update { it.copy(updated = emptySet(), notice = removedNotice(name), undoRemoval = true, undoStop = null) }
        }
    }

    /** MP-77: restore the plan before the last change. */
    fun undo() {
        if (_ui.value.busy || _ui.value.adding) return
        viewModelScope.launch { store.update { it.undone() }; _ui.update { it.copy(updated = emptySet(), error = null, notice = "Last change undone", undoRemoval = false, undoStop = null) } }
    }

    fun noticeShown() = _ui.update { it.copy(notice = null, review = null, undoRemoval = false, undoStop = null) }
}
