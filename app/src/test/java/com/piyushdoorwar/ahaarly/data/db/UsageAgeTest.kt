package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.ui.day.usageKeptFrom
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class UsageAgeTest {
    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java).allowMainThreadQueries().build()
    private val old = FoodEntry(
        id = "old", date = "2026-12-08", eaten_at = 1796715000000L, eaten_at_offset = 0, meal_type = "lunch",
        name = "Invented dal", brand = null, quantity = 1.0, unit = "bowl", kcal = 210.0, protein_g = 11.0,
        carbs_g = 27.0, fat_g = 7.0, fiber_g = 2.0, nutrients = "{}", confidence = "high", note = null,
        status = "synced", proposal_message_id = null, hc_record_id = "record", hc_version = 2, synced_at = 1L,
        created_at = 1L, updated_at = 1L,
    )

    @After fun close() = db.close()

    private fun usage(at: LocalDate) = UsageRow(created_at = at.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), purpose = "chat",
        date = at.toString(), model = "test", input_tokens = 1, output_tokens = 1, cache_creation_tokens = 0, cache_read_tokens = 0,
        stop_reason = null, request_id = null)

    @Test fun `QR-14 usage rows go after 13 months and food never goes by age`() = runBlocking {
        val today = LocalDate.parse("2028-02-10")
        assertEquals(LocalDate.parse("2027-01-10"), usageKeptFrom(today))
        for (day in listOf("2027-01-09", "2027-01-10", "2028-02-10")) db.dayDao().insertUsage(usage(LocalDate.parse(day)))
        db.dayDao().insertEntries(listOf(old))
        assertEquals(1, db.dayDao().deleteUsageBefore(usageKeptFrom(today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()))
        assertEquals(listOf("2028-02-10", "2027-01-10"), db.dayDao().observeUsage().first().map { it.date })
        assertNotNull(db.dayDao().entry("old"))
    }
}
