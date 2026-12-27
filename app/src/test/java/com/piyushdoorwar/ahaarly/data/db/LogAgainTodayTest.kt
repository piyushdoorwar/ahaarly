package com.piyushdoorwar.ahaarly.data.db

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class LogAgainTodayTest {
    private val context = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java).allowMainThreadQueries().build()
    private val chat = DayChatRepository(db, PhotoStore(context), ClaudeService(
        loadTool = { error("No Claude tool") }, connect = { _, _ -> error("No Claude call") }), HealthConnectGateway(context))
    private val today = LocalDate.parse("2026-12-20")
    private val now = today.atTime(13, 0).atZone(ZoneOffset.UTC)
    private val old = FoodEntry(
        id = "old", date = "2026-12-08", eaten_at = 1796715000000L, eaten_at_offset = 0, meal_type = "lunch",
        name = "Invented dal", brand = null, quantity = 1.0, unit = "bowl", kcal = 210.0, protein_g = 11.0,
        carbs_g = 27.0, fat_g = 7.0, fiber_g = 2.0, nutrients = "{}", confidence = "high", note = null,
        status = "synced", proposal_message_id = null, hc_record_id = "record", hc_version = 2, synced_at = 1L,
        created_at = 1L, updated_at = 1L,
    )

    @After fun close() = db.close()

    @Test fun `FL-21 an old entry is copied to today's chat as a proposal and names its message`() = runBlocking {
        db.dayDao().insertEntries(listOf(old))
        val message = chat.logAgainMessage("day:$today", today, listOf("old"), emptyList(), now)
        assertNotNull(message)
        val copy = db.dayDao().proposalEntries(message!!).single()
        assertEquals("proposed", copy.status)
        assertEquals(today.toString(), copy.date)
        assertEquals("Invented dal", copy.name)
        assertNull(copy.hc_record_id)
        assertEquals("Copied from Tue 8 Dec", db.dayDao().messages("day:$today").last { it.id == message }.text)
        assertEquals("synced", db.dayDao().entry("old")?.status)
    }

    @Test fun `FL-21 an entry that is gone copies nothing`() = runBlocking {
        assertNull(chat.logAgainMessage("day:$today", today, listOf("missing"), emptyList(), now))
        assertEquals(0, db.dayDao().messages("day:$today").size)
    }
}
