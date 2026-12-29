package com.piyushdoorwar.ahaarly.ui.barcode

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.claude.claudeFailure
import com.piyushdoorwar.ahaarly.core.auth.AuthPolicy
import com.piyushdoorwar.ahaarly.core.barcode.parsePackMeasure
import com.piyushdoorwar.ahaarly.core.chat.ModelRouting
import com.piyushdoorwar.ahaarly.core.chat.ReplyFailure
import com.piyushdoorwar.ahaarly.core.model.FoodReference
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.db.MyFoodRepository
import com.piyushdoorwar.ahaarly.data.db.recordUsage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class BarcodeLookupState(
    val input: String = "",
    val lookingUp: Boolean = false,
    val searching: Boolean = false,
    val error: String? = null,
    val missing: Boolean = false,
    val unavailable: Boolean = false,
    val scanning: Boolean = true,
    val confirmSearch: Boolean = false,
    val returnToSearch: Boolean = false,
)

internal sealed interface BarcodeLookupEvent {
    data class Match(val match: BarcodeMatch) : BarcodeLookupEvent
    data class Unauthorized(val statusCode: Int, val sessionToken: String) : BarcodeLookupEvent
    data class SeedMiss(val barcode: String) : BarcodeLookupEvent
}

/** APP-8: owns barcode lookup and paid web-search coroutines so rotation preserves state and in-flight work. */
internal class BarcodeLookupViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val _state = MutableStateFlow(BarcodeLookupState())
    val state = _state.asStateFlow()

    private val _events = MutableSharedFlow<BarcodeLookupEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    private var activeSessionKey: String? = null
    private var lookupJob: Job? = null
    private var searchJob: Job? = null

    fun ensureInitialized(sessionKey: String, recheck: FoodReference?, hasSeedMiss: Boolean) {
        if (activeSessionKey == sessionKey) return
        activeSessionKey = sessionKey
        lookupJob?.cancel()
        searchJob?.cancel()
        val initialBarcode = recheck?.food?.barcode.orEmpty()
        _state.value = BarcodeLookupState(
            input = initialBarcode,
            scanning = recheck == null,
        )
        if (recheck != null && initialBarcode.isNotBlank()) {
            lookup(initialBarcode, viaScan = false, recheck = recheck, hasSeedMiss = hasSeedMiss)
        }
    }

    fun reset() {
        activeSessionKey = null
        lookupJob?.cancel()
        searchJob?.cancel()
        _state.value = BarcodeLookupState()
    }

    fun setInput(value: String) {
        _state.update {
            it.copy(input = value, error = null, missing = false, unavailable = false, returnToSearch = false)
        }
    }

    fun setScanning(scanning: Boolean) {
        _state.update {
            if (scanning) it.copy(error = null, unavailable = false, returnToSearch = false, scanning = true)
            else it.copy(scanning = false)
        }
    }

    fun openConfirmSearch() {
        _state.update { it.copy(returnToSearch = true, confirmSearch = true) }
    }

    fun dismissConfirmSearch() {
        _state.update { it.copy(confirmSearch = false) }
    }

    fun onScanned(barcode: String, recheck: FoodReference?, hasSeedMiss: Boolean) {
        _state.update { it.copy(scanning = false, input = barcode) }
        lookup(barcode, viaScan = true, recheck = recheck, hasSeedMiss = hasSeedMiss)
    }

    fun lookup(barcode: String, viaScan: Boolean, recheck: FoodReference?, hasSeedMiss: Boolean) {
        lookupJob?.cancel()
        lookupJob = viewModelScope.launch {
            _state.update { it.copy(lookingUp = true, error = null, missing = false, unavailable = false) }
            try {
                if (recheck == null && !hasSeedMiss) {
                    val saved = MyFoodRepository(container.database).findByBarcode(barcode)
                    if (saved != null) {
                        container.telemetry.recordFeature(
                            "barcode_lookup", "barcode", detail = if (viaScan) "scan_hit" else "manual_hit",
                        )
                        container.reportLocalCatalogMatch()
                        _events.emit(BarcodeLookupEvent.Match(BarcodeMatch(saved.food, saved.id)))
                        return@launch
                    }
                }
                val session = container.sessions.useSaved()
                if (session == null) {
                    _state.update { it.copy(error = "Sign in again to use the online catalog.", unavailable = true) }
                    return@launch
                }
                try {
                    val result = container.authClient.lookupBarcode(barcode, session)
                    container.telemetry.recordFeature(
                        "barcode_lookup", "barcode", detail = if (viaScan) "scan_hit" else "manual_hit",
                    )
                    _events.emit(
                        BarcodeLookupEvent.Match(
                            BarcodeMatch(
                                food = result.asFood(),
                                savedId = recheck?.id,
                                fromCatalog = true,
                                catalogVersion = result.version,
                                printedServing = result.product.servingSize?.let(::parsePackMeasure)
                                    ?.takeIf { it.basis.unit == result.product.basis }?.amount,
                                nutritionInsights = result.nutritionInsights(),
                            ),
                        ),
                    )
                } catch (e: BackendAuthClient.AuthHttpException) {
                    when {
                        e.statusCode == BackendAuthClient.UPDATE_REQUIRED -> {
                            if (recheck == null) _state.update { it.copy(error = "This barcode isn't saved in My Foods.") }
                        }
                        AuthPolicy.isAuthoritativeSignOutStatus(e.statusCode) -> {
                            _events.emit(BarcodeLookupEvent.Unauthorized(e.statusCode, session))
                        }
                        e.statusCode == 404 && e.errorCode == "product_not_found" -> {
                            container.telemetry.recordFeature(
                                "barcode_lookup", "barcode", detail = if (viaScan) "scan_miss" else "manual_miss",
                            )
                            if (!hasSeedMiss) _state.update { it.copy(missing = true) }
                            else _events.emit(BarcodeLookupEvent.SeedMiss(barcode))
                        }
                        e.statusCode == 429 -> {
                            _state.update { it.copy(error = e.retryMessage(), unavailable = true) }
                        }
                        else -> {
                            container.telemetry.recordFeature("barcode_lookup", "barcode", detail = "lookup_error")
                            container.telemetry.recordError("backend_error", "barcode", e, httpStatus = e.statusCode)
                            _state.update { it.copy(error = "Couldn't reach the Ahaarly catalog. Try again.", unavailable = true) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                container.telemetry.recordFeature("barcode_lookup", "barcode", detail = "lookup_error")
                container.telemetry.recordError("backend_error", "barcode", e)
                _state.update { it.copy(error = "Couldn't reach the Ahaarly catalog. Try again.", unavailable = true) }
            } finally {
                _state.update { it.copy(lookingUp = false) }
            }
        }
    }

    fun searchWeb(barcode: String) {
        if (_state.value.searching) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.update { it.copy(confirmSearch = false, error = null, searching = true) }
            var sessionToken: String? = null
            try {
                val session = container.sessions.useSaved()
                sessionToken = session
                if (session == null) {
                    _state.update { it.copy(error = "Sign in again to search the web.") }
                    return@launch
                }
                val route = ModelRouting.chat(newPhotos = false)
                val food = container.claude.searchBarcode(
                    session, route, barcode,
                    container.database.dayDao().recordUsage("barcode_web_search", route),
                )
                if (food == null) {
                    _state.update {
                        it.copy(error = "No matching cited product with complete nutrition was found. Photograph the label or enter details manually.")
                    }
                } else {
                    _events.emit(BarcodeLookupEvent.Match(BarcodeMatch(food, webResult = true)))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = claudeFailure(e)
                val status = failure.httpStatus
                if (status != null && sessionToken != null) container.reportUnauthorizedSession(status, sessionToken)
                if (ReplyFailure.needsCredits(failure.reason)) container.requestInsufficientCreditsPrompt()
                val msg = if (ReplyFailure.needsCredits(failure.reason)) ReplyFailure.message(failure.reason)
                    else "Couldn't finish the web search. Try again, photograph the label or enter details manually."
                _state.update { it.copy(error = msg) }
            } finally {
                container.requestCreditsRefresh()
                _state.update { it.copy(searching = false) }
            }
        }
    }
}
