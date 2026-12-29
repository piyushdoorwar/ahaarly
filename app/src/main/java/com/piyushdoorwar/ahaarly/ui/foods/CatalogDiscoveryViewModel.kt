package com.piyushdoorwar.ahaarly.ui.foods

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryHit
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryPage
import com.piyushdoorwar.ahaarly.core.barcode.CatalogDiscoveryRequest
import com.piyushdoorwar.ahaarly.core.barcode.parsePackMeasure
import com.piyushdoorwar.ahaarly.data.auth.BackendAuthClient
import com.piyushdoorwar.ahaarly.data.hasNetwork
import com.piyushdoorwar.ahaarly.ui.barcode.BarcodeMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class CatalogDiscoveryState(
    val query: String = "",
    val selected: Set<String> = emptySet(),
    val filtersOpen: Boolean = false,
    val request: CatalogDiscoveryRequest? = null,
    val page: CatalogDiscoveryPage? = null,
    val error: String? = null,
    val busy: Boolean = false,
    val opening: String? = null,
    val results: List<CatalogDiscoveryHit> = emptyList(),
    val examined: Int = 0,
    val incomplete: Int = 0,
)

/** APP-8: owns catalog discovery search and product opening in viewModelScope so rotation preserves state. */
internal class CatalogDiscoveryViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val _state = MutableStateFlow(CatalogDiscoveryState())
    val state = _state.asStateFlow()

    private val _matches = MutableSharedFlow<BarcodeMatch>(extraBufferCapacity = 2)
    val matches = _matches.asSharedFlow()

    private var searchJob: Job? = null
    private var openJob: Job? = null

    fun setQuery(value: String) {
        _state.update { it.copy(query = value.take(200)) }
    }

    fun toggleFilters() {
        _state.update { it.copy(filtersOpen = !it.filtersOpen) }
    }

    fun toggleLabel(id: String) {
        _state.update {
            val next = if (id in it.selected) it.selected - id else it.selected + id
            it.copy(selected = next)
        }
    }

    fun clear() {
        searchJob?.cancel()
        openJob?.cancel()
        _state.value = CatalogDiscoveryState()
    }

    fun submit(next: CatalogDiscoveryRequest) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.update { current ->
                if (next.offset == 0) {
                    current.copy(
                        results = emptyList(), examined = 0, incomplete = 0, page = null,
                        error = null, request = next, busy = true,
                    )
                } else {
                    current.copy(error = null, request = next, busy = true)
                }
            }
            try {
                val session = container.sessions.useSaved()
                if (session == null) {
                    _state.update { it.copy(error = "Sign in to search the catalog.") }
                    return@launch
                }
                val response = container.authClient.discoverCatalog(next, session)
                _state.update { current ->
                    current.copy(
                        results = (current.results + response.products).distinctBy { it.barcode },
                        examined = current.examined + response.examined,
                        incomplete = current.incomplete + response.incomplete,
                        page = response,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackendAuthClient.AuthHttpException) {
                val msg = when (e.statusCode) {
                    401, 403 -> "Sign in again to search the catalog."
                    429 -> e.retryMessage()
                    BackendAuthClient.UPDATE_REQUIRED -> "Update Ahaarly to search the catalog."
                    else -> CATALOG_SEARCH_FAILED
                }
                _state.update { it.copy(error = msg) }
            } catch (_: Exception) {
                _state.update { it.copy(error = if (hasNetwork(getApplication())) CATALOG_SEARCH_FAILED else CATALOG_SEARCH_OFFLINE) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun openProduct(barcode: String) {
        if (_state.value.opening != null) return
        openJob?.cancel()
        openJob = viewModelScope.launch {
            _state.update { it.copy(opening = barcode, error = null) }
            try {
                val session = container.sessions.useSaved()
                if (session == null) {
                    _state.update { it.copy(error = "Sign in again to open this product.") }
                    return@launch
                }
                val product = container.authClient.lookupBarcode(barcode, session)
                _matches.emit(
                    BarcodeMatch(
                        food = product.asFood(),
                        fromCatalog = true,
                        catalogVersion = product.version,
                        nutritionInsights = product.nutritionInsights(),
                        printedServing = product.product.servingSize?.let(::parsePackMeasure)
                            ?.takeIf { it.basis.unit == product.product.basis }?.amount,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(error = "Couldn't open this product. It may have changed. Search again.") }
            } finally {
                _state.update { it.copy(opening = null) }
            }
        }
    }
}

/** UC-27: the catalog search's error and offline states. */
internal const val CATALOG_SEARCH_FAILED = "Couldn't search the catalog. Try again."
internal const val CATALOG_SEARCH_OFFLINE = "No connection. Saved foods still work."
