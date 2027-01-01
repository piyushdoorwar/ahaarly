package com.piyushdoorwar.ahaarly.data.db

import com.piyushdoorwar.ahaarly.core.chat.DigestFood
import com.piyushdoorwar.ahaarly.core.chat.WeekDigest
import com.piyushdoorwar.ahaarly.core.chat.weekDigest
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.dashboard.ExternalRecord
import com.piyushdoorwar.ahaarly.core.dashboard.otherRecords
import com.piyushdoorwar.ahaarly.core.time.DayBoundary
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.NutritionRecordMapper
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException

/** MP-10: foreground, read-only adapter, following the same source rules as DH-06. */
internal class MealPlanningContext(private val dao: DayDao, private val health: HealthConnectGateway) {
    suspend fun digest(settings: Settings, today: LocalDate, zone: ZoneId, now: Instant,
        onFailure: () -> Unit = {}): WeekDigest {
        val first = today.minusDays(7)
        val local = (7L downTo 0L).flatMap { offset ->
            val day = today.minusDays(offset)
            dao.entries(day.toString()).filter(FoodEntry::isLogged)
                .filter { Instant.ofEpochMilli(it.eaten_at) <= now }
                .map { DigestFood(day, it.foodItem().recordName, it.foodItem().allValues()) }
        }
        var externalNote: String? = null
        var sourceComplete = true
        val external = if (DashboardSource.NUTRITION !in settings.dashboardSources) {
            externalNote = "Other-app nutrition not enabled; digest uses local food log."
            emptyList()
        } else try {
            if (health.readPermission !in health.grantedPermissions()) {
                sourceComplete = false
                externalNote = "Other-app nutrition permission unavailable; local amounts are partial."
                emptyList()
            } else otherRecords(health.readRange(DayBoundary.startOf(first, zone).toInstant(), now).map { record ->
                ExternalRecord(record.metadata.dataOrigin.packageName, record.metadata.id,
                    DigestFood(DayBoundary.dayOf(record.startTime, zone), record.name ?: "Nutrition entry",
                        NutritionRecordMapper.readNutrients(record)))
            }, health.ownPackageName).filter { it.date in first..today }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onFailure()
            sourceComplete = false
            externalNote = "Other-app nutrition could not be read; local amounts are partial."
            emptyList()
        }
        // MP-10b: today's targets are the ones in effect, worked out or typed.
        val targets = { date: LocalDate ->
            val recorded = settings.dashboard.targetsOn(date)
            if (date != today) recorded else recorded.copy(
                calories = settings.calorieTargetOn(date), protein = settings.proteinTargetOn(date))
        }
        return weekDigest(today, local + external, targets,
            "high_fiber" in settings.aboutMe.foodPreferences.focus, externalNote, sourceComplete)
    }
}
