package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.lookup.HealthKind
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.claude.claudeError
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.data.catalog.CatalogDraftWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class KeyState(val ending: String? = null, val busy: Boolean = false, val message: String? = null,
    val verifiedSaveId: String? = null)
data class ProfileAction(val busy: Boolean = false, val error: String? = null)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    val gateway = container.health
    val settings = container.settings.values.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val usage = container.database.dayDao().observeUsage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val loggedMealGroups = container.database.dayDao().observeLoggedMealGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _key = MutableStateFlow(KeyState())
    val key = _key.asStateFlow()
    private val _permissions = MutableStateFlow<Set<String>>(emptySet())
    val permissions = _permissions.asStateFlow()
    private val _profileAction = MutableStateFlow(ProfileAction())
    val profileAction = _profileAction.asStateFlow()
    private val _usageClear = MutableStateFlow(UsageClearFeedback())
    val usageClear = _usageClear.asStateFlow()

    init {
        viewModelScope.launch { container.settings.initializeDashboard() }
        runKeyAction { it.copy(ending = container.keys.ending()) }
    }

    fun refreshPermissions() {
        viewModelScope.launch {
            try {
                _permissions.value = gateway.grantedPermissions()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _permissions.value = emptySet()
            }
        }
    }

    suspend fun offerNutritionPermission(): Boolean = try {
        gateway.availability() == HealthConnectGateway.Availability.AVAILABLE &&
            gateway.writePermission !in gateway.grantedPermissions()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    fun markNutritionPromptSeen(onSaved: () -> Unit) {
        viewModelScope.launch {
            container.settings.markNutritionPromptSeen()
            onSaved()
        }
    }

    fun saveKey(text: String): String? {
        if (_key.value.busy) return null
        val saveId = java.util.UUID.randomUUID().toString()
        runKeyAction {
            val value = text.trim()
            container.keys.save(value)
            val saved = it.copy(ending = value.takeLast(4))
            _key.value = saved.copy(busy = true)
            // ST-07: retain the previous model list if refresh fails.
            refreshModels(value, saved, saveId)
        }
        return saveId
    }

    fun testKey() = runKeyAction {
        val saved = container.keys.useSaved() ?: return@runKeyAction it.copy(message = "Save a key first.")
        refreshModels(saved, it)
    }

    private suspend fun refreshModels(saved: String, state: KeyState, saveId: String? = null): KeyState {
        _key.value = state.copy(busy = true, message = "Loading models…")
        return try {
            val models = container.claude.models(saved)
            container.settings.cacheModels(models)
            state.copy(message = "Key accepted.", verifiedSaveId = saveId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state.copy(message = claudeError(e, testing = true))
        }
    }

    fun removeKey() = runKeyAction {
        container.keys.clear()
        val removed = it.copy(ending = null)
        _key.value = removed.copy(busy = true)
        container.settings.clearModels()
        removed.copy(message = "Key removed")
    }

    fun profilePhoto(filename: String) = container.photos.profilePhoto(filename)

    fun saveProfile(name: String, about: AboutMe, fluids: Int?, steps: Int?, onSaved: () -> Unit) = runProfileAction("Couldn't save your profile.") {
        container.settings.saveProfile(name.trim(), about, fluids, steps)
        onSaved()
    }

    fun replaceProfilePhoto(uri: Uri?) = runProfileAction("Couldn't update your profile photo.") {
        val replacement = uri?.let { container.photos.saveProfilePhoto(it) }
        val previous = try {
            container.settings.setProfilePhoto(replacement?.name)
        } catch (e: Exception) {
            withContext(Dispatchers.IO) { replacement?.delete() }
            throw e
        }
        withContext(Dispatchers.IO) { previous?.let(::profilePhoto)?.delete() }
    }

    private fun runProfileAction(error: String, action: suspend () -> Unit) {
        if (_profileAction.value.busy) return
        _profileAction.value = ProfileAction(busy = true)
        viewModelScope.launch {
            _profileAction.value = try {
                action()
                ProfileAction()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ProfileAction(error = error)
            }
        }
    }

    /** HX-01: sharing a kind needs its Health Connect read permission. */
    fun setShared(kind: HealthKind, on: Boolean) {
        viewModelScope.launch { container.settings.setShared(kind, on) }
    }

    fun setGlassSize(ml: Double) {
        viewModelScope.launch { container.settings.setGlassSize(ml) }
    }

    fun markAiSetupSeen(accountId: String, onSaved: () -> Unit, onError: () -> Unit) {
        viewModelScope.launch {
            try {
                if (container.settings.markAiSetupSeen(accountId)) onSaved() else onError()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { onError() }
        }
    }

    fun markQuickNoticeSeen(onSaved: () -> Unit) {
        viewModelScope.launch { container.settings.markQuickNoticeSeen(); onSaved() }
    }

    fun setPhotoDays(days: Int) {
        viewModelScope.launch { container.settings.setPhotoDays(days) }
    }

    /** ST-15, OB-05: toggles anonymous diagnostics and usage; turning off clears queued telemetry and resets installId. */
    fun setDiagnosticsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.telemetry.setDiagnosticsEnabled(enabled) }
    }

    fun setMealPlanSuggestion(enabled: Boolean) {
        viewModelScope.launch { container.settings.setMealPlanSuggestion(enabled) }
    }

    fun setSavePackagedFoods(enabled: Boolean) {
        viewModelScope.launch { container.settings.setSavePackagedFoods(enabled) }
    }

    fun setShareCatalogProducts(enabled: Boolean) {
        viewModelScope.launch {
            container.settings.setShareCatalogProducts(enabled)
            if (!enabled) {
                CatalogDraftWorker.cancelPending(getApplication())
                val dao = container.database.dayDao()
                dao.actions().filter { it.type == com.piyushdoorwar.ahaarly.data.db.PACKAGED_SHARE &&
                    it.state in setOf("consent", "ready", "queued") }.forEach {
                    dao.transitionAction(it.id, it.state, "not_shared")
                }
            }
        }
    }

    fun requestUsageClear() {
        _usageClear.value = _usageClear.value.open()
    }

    fun cancelUsageClear() {
        _usageClear.value = _usageClear.value.dismiss()
    }

    fun clearUsage() {
        val before = _usageClear.value
        val started = before.start()
        if (started == before) return
        _usageClear.value = started
        viewModelScope.launch {
            try {
                container.database.dayDao().clearUsage()
                _usageClear.value = started.succeed()
            } catch (e: CancellationException) {
                _usageClear.value = started.fail()
                throw e
            } catch (_: Exception) {
                _usageClear.value = started.fail()
            }
        }
    }

    private fun runKeyAction(run: suspend (KeyState) -> KeyState) {
        val state = _key.value.copy(verifiedSaveId = null)
        if (state.busy) return
        _key.value = state.copy(busy = true, message = null)
        viewModelScope.launch {
            _key.value = try {
                run(state).copy(busy = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _key.value.copy(busy = false, message = "Couldn't access the encrypted API key.")
            }
        }
    }
}
