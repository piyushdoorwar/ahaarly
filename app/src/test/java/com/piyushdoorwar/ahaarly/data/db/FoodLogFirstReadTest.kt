package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.health.connect.client.records.NutritionRecord
import androidx.room.Room
import com.piyushdoorwar.ahaarly.core.model.FoodItem
import com.piyushdoorwar.ahaarly.data.prefs.Settings
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import com.piyushdoorwar.ahaarly.health.HealthSyncGateway
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** FL-23: a saved entry comes from the phone's own data and never waits for Health Connect. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class FoodLogFirstReadTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AhaarlyDatabase::class.java).build()
    private val day = LocalDate.parse("2026-12-10")

    @After fun close() = db.close()

    @Test fun `FL-23 a just-saved entry is in the log while Health Connect is still writing`() = runBlocking {
        val health = Stuck()
        val settings = MutableStateFlow(Settings(photoDays = 7))
        val sync = EntrySyncRepository(db.dayDao(), health, settings, DrinkRepository(db, health, settings))
        val food = FoodEntry("food", day.toString(), 1, 0, "lunch", "Invented dal", null, 100.0, "g", 100.0, 5.0, 11.0, 4.0, null, "{}",
            "high", null, proposal_message_id = null, status = "proposed", created_at = 1, updated_at = 2)
        val saving = launch(Dispatchers.Default) { sync.approveNew(food, ZoneOffset.UTC, { false }) }
        withTimeout(10_000) {
            health.writing.await()
            assertEquals(listOf("food"), db.dayDao().observeEntries(day.toString()).first { it.isNotEmpty() }.map(FoodEntry::id))
        }
        saving.cancel()
    }

    private class Stuck : HealthSyncGateway {
        val writing = CompletableDeferred<Unit>()
        override val writePermission = "write"
        override val readPermission = "read"
        override val hydrationWritePermission = "water"
        override val ownPackageName = "test"
        override fun availability() = HealthConnectGateway.Availability.AVAILABLE
        override suspend fun grantedPermissions() = setOf("write")
        override suspend fun hasWritePermission() = true
        override suspend fun write(items: List<FoodItem>): List<String> { writing.complete(Unit); awaitCancellation() }
        override suspend fun delete(clientId: String) = Unit
        override suspend fun readRange(start: Instant, end: Instant) = emptyList<NutritionRecord>()
        override suspend fun writeDrink(drink: DrinkEntry) = Unit
        override suspend fun deleteDrink(id: String) = Unit
    }
}
