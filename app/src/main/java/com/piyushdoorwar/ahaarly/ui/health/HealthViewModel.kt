package com.piyushdoorwar.ahaarly.ui.health

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.core.model.MealType
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HealthUiState(
    val availability: HealthConnectGateway.Availability = HealthConnectGateway.Availability.UNAVAILABLE,
    val granted: Boolean = false,
    val message: String? = null,
    val busy: Boolean = false,
)

/** HC-03, HC-04, M1: availability, permission, and the hardcoded test write. */
class HealthViewModel(app: Application) : AndroidViewModel(app) {
    val gateway = HealthConnectGateway(app)
    private val _state = MutableStateFlow(HealthUiState())
    val state: StateFlow<HealthUiState> = _state.asStateFlow()

    init { refresh() }

    fun refresh() {
        val availability = gateway.availability()
        _state.value = _state.value.copy(availability = availability)
        if (availability != HealthConnectGateway.Availability.AVAILABLE) return
        viewModelScope.launch {
            val granted = runCatching { gateway.hasWritePermission() }.getOrDefault(false)
            _state.value = _state.value.copy(granted = granted)
        }
    }

    fun onPermissionResult(granted: Set<String>) {
        _state.value = _state.value.copy(
            granted = granted.containsAll(gateway.permissions),
            message = if (granted.containsAll(gateway.permissions)) null else "Health Connect access was not granted",
        )
    }

    /** M1: one fixed record; writing it twice must leave one record (HC-06). */
    fun writeTestRecord() {
        _state.value = _state.value.copy(busy = true, message = null)
        viewModelScope.launch {
            val now = Instant.now()
            val item = FoodItem(
                id = TEST_RECORD_ID,
                name = "Ahaarly test",
                quantity = 1.0,
                unit = "serving",
                mealType = MealType.SNACK,
                eatenAt = now,
                eatenAtOffset = ZoneId.systemDefault().rules.getOffset(now),
                kcal = 100.0, proteinG = 2.0, carbsG = 18.0, fatG = 2.5, fiberG = 1.0,
                nutrients = mapOf("sugar" to 9.0, "sodium" to 120.0, "vitamin_c" to 15.0),
                // Version from the clock so each press replaces the previous test record.
                hcVersion = now.toEpochMilli(),
            )
            val result = runCatching {
                gateway.write(listOf(item))
                // HC-16: read it back and report what Health Connect actually stored.
                gateway.readRange(now.minusSeconds(60), now.plusSeconds(120))
                    .filter { it.metadata.clientRecordId == TEST_RECORD_ID }
            }
            _state.value = _state.value.copy(
                busy = false,
                message = result.fold(
                    onSuccess = { records ->
                        val r = records.singleOrNull()
                        if (r == null) "Written, but read-back found ${records.size} matching records"
                        else "Written and read back: ${r.energy?.inKilocalories?.toInt()} kcal, " +
                            "protein ${r.protein?.inGrams} g, carbs ${r.totalCarbohydrate?.inGrams} g, " +
                            "fat ${r.totalFat?.inGrams} g, sodium ${r.sodium?.inGrams?.times(1000)} mg"
                    },
                    onFailure = { "Write failed: ${it.javaClass.simpleName}" },
                ),
            )
        }
    }

    private companion object {
        const val TEST_RECORD_ID = "ahaarly-m1-test-record"
    }
}
