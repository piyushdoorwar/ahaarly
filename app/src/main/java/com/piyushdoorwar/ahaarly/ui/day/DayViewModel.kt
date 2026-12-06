package com.piyushdoorwar.ahaarly.ui.day

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.claude.claudeError
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DayContent(
    val day: LocalDate,
    val messages: List<ChatMessage> = emptyList(),
    val entries: List<FoodEntry> = emptyList(),
)

data class OtherNutrition(val id: String, val name: String, val source: String, val time: ZonedDateTime, val kcal: Double?)

data class ChatDraft(val text: String = "", val photos: List<File> = emptyList())

data class ChatAction(
    val busy: Boolean = false,
    val sending: Boolean = false,
    val error: String? = null,
    val needsKey: Boolean = false,
    val replyText: String = "",
)

@OptIn(ExperimentalCoroutinesApi::class)
class DayViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val dao = container.database.dayDao()
    val photos = container.photos
    private val _today = MutableStateFlow(actualToday())
    val today = _today.asStateFlow()
    private val _day = MutableStateFlow(_today.value)
    val day = _day.asStateFlow()
    private val _drafts = MutableStateFlow<Map<LocalDate, ChatDraft>>(emptyMap())
    val drafts = _drafts.asStateFlow()
    private val _action = MutableStateFlow(ChatAction())
    val action = _action.asStateFlow()
    private var foreground = false
    private var visibleDay: LocalDate? = null
    private var readJob: Job? = null
    private val _otherNutrition = MutableStateFlow<List<OtherNutrition>>(emptyList())
    val otherNutrition = _otherNutrition.asStateFlow()
    private var cleanupDay: LocalDate? = null
    private var cleanupSetting: Int? = null

    val content = _day.flatMapLatest { day ->
        combine(dao.observeMessages(day.toString()), dao.observeEntries(day.toString())) { messages, entries ->
            DayContent(day, messages, entries)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DayContent(_day.value))

    fun refreshDate(active: Boolean = foreground) {
        foreground = active
        if (!active) return
        val actual = actualToday()
        val previous = _today.value
        _today.value = actual
        if (_day.value == previous && !_action.value.busy || _day.value > actual) {
            _day.value = actual
        }
        viewModelScope.launch {
            val days = container.settings.values.first().photoDays
            if (actual != cleanupDay || days != cleanupSetting) {
                photos.prune(actual, days)
                cleanupDay = actual
                cleanupSetting = days
            }
        }
    }

    fun showDay(date: LocalDate) {
        visibleDay = date
        _otherNutrition.value = emptyList()
        refreshOtherNutrition(date)
    }

    fun hideDay(date: LocalDate) {
        if (visibleDay != date) return
        visibleDay = null
        readJob?.cancel()
        _otherNutrition.value = emptyList()
    }

    private fun refreshOtherNutrition(date: LocalDate) {
        if (visibleDay != date) return
        readJob?.cancel()
        val zone = ZoneId.systemDefault()
        readJob = viewModelScope.launch {
            val health = container.health
            try {
                if (health.readPermission !in health.grantedPermissions()) return@launch
                val start = DayBoundary.startOf(date, zone).toInstant()
                val end = DayBoundary.endExclusive(date, zone).toInstant()
                val records = health.readRange(start, end)
                _otherNutrition.value = records.asSequence()
                    .filter { it.metadata.dataOrigin.packageName != health.ownPackageName }
                    .filter { it.startTime >= start && it.startTime < end }
                    .sortedBy { it.startTime }
                    .map {
                        OtherNutrition(
                            id = it.metadata.id,
                            name = it.name.orEmpty().ifBlank { "Nutrition record" },
                            source = health.sourceLabel(it.metadata.dataOrigin.packageName),
                            time = it.startTime.atZone(zone),
                            kcal = it.energy?.inKilocalories,
                        )
                    }.toList()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _otherNutrition.value = emptyList()
            }
        }
    }

    fun select(date: LocalDate) {
        if (_action.value.busy || date > actualToday()) return
        _day.value = date
        _action.value = ChatAction()
    }

    fun type(text: String) = updateDraft(_day.value) { it.copy(text = text) }

    fun appendDictation(day: LocalDate, transcript: String) {
        updateDraft(day) { draft ->
            val separator = if (draft.text.isNotEmpty() && !draft.text.last().isWhitespace()) " " else ""
            draft.copy(text = draft.text + separator + transcript)
        }
    }

    fun removePhoto(file: File) {
        updateDraft(_day.value) { it.copy(photos = it.photos - file) }
        file.delete()
    }

    fun prepareCamera(): Uri? = try {
        photos.cameraTarget()
    } catch (_: Exception) {
        showError("Couldn't open a file for the camera.")
        null
    }

    fun showError(message: String) {
        _action.value = ChatAction(error = message)
    }

    fun attach(day: LocalDate, uris: List<Uri>, camera: Boolean = false) {
        if (_action.value.busy) {
            if (camera) uris.forEach(photos::deleteCameraTarget)
            return
        }
        val slots = PhotoPolicy.MAX_ATTACHMENTS - (_drafts.value[day]?.photos?.size ?: 0)
        if (slots <= 0 || uris.isEmpty()) {
            if (camera) uris.forEach(photos::deleteCameraTarget)
            return
        }
        runAction {
            try {
                for (uri in uris.take(slots)) {
                    val file = photos.stage(uri)
                    updateDraft(day) { it.copy(photos = it.photos + file) }
                }
            } finally {
                if (camera) uris.forEach(photos::deleteCameraTarget)
            }
        }
    }

    fun send(retry: Boolean = false) {
        val day = _day.value
        val draft = _drafts.value[day] ?: ChatDraft()
        if (!retry && draft.text.isBlank() && draft.photos.isEmpty()) return
        runAction(sending = true) {
            val key = container.keys.useSaved()
            if (key == null) {
                _action.value = ChatAction(error = "Add an Anthropic API key to chat.", needsKey = true)
                return@runAction
            }
            val now = ZonedDateTime.now()
            if (!retry) {
                container.chat.startTurn(day, draft.text.trim(), draft.photos, now)
                _drafts.value = _drafts.value - day
            }
            val error = try {
                val text = StringBuilder()
                container.chat.complete(day, key, container.settings.values.first(), now) { chunk ->
                    _action.value = _action.value.copy(replyText = text.append(chunk).toString())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                claudeError(e)
            }
            _action.value = ChatAction(error = error, needsKey = error == "Key rejected, check Settings")
        }
    }

    fun edit(row: FoodEntry) = runAction {
        val stored = dao.entries(row.date).firstOrNull { it.id == row.id }
        if (stored?.status == "proposed") dao.updateEntries(listOf(row))
    }

    fun removeItem(id: String) = runAction { dao.removeProposalItem(id) }

    fun discard(messageId: String) = runAction { dao.discardProposal(messageId) }

    fun approve(entries: List<FoodEntry>) {
        val day = _day.value
        runAction {
            container.sync.approve(day, entries, ZoneId.systemDefault()) { visibleDay == day }
        }
    }

    fun retrySync() {
        val day = _day.value
        runAction {
            container.sync.retry(day, ZoneId.systemDefault()) { visibleDay == day }
        }
    }

    private fun runAction(sending: Boolean = false, block: suspend () -> Unit) {
        if (_action.value.busy) return
        _action.value = ChatAction(busy = true, sending = sending)
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _action.value = ChatAction(error = "Couldn't complete that action. Try again.")
            } finally {
                if (_action.value.busy) _action.value = ChatAction()
            }
        }
    }

    private fun updateDraft(day: LocalDate, change: (ChatDraft) -> ChatDraft) {
        _drafts.value += day to change(_drafts.value[day] ?: ChatDraft())
    }

    private fun actualToday(): LocalDate = DayBoundary.dayOf(Instant.now(), ZoneId.systemDefault())
}
