package com.piyushdoorwar.ahaarly.ui.dashboard

import com.piyushdoorwar.ahaarly.data.db.DRINK_DELETING
import com.piyushdoorwar.ahaarly.data.db.DRINK_LOCAL
import com.piyushdoorwar.ahaarly.data.db.DRINK_PENDING
import com.piyushdoorwar.ahaarly.data.db.DRINK_SYNCED
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.ui.components.ActivityStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DrinkCardTest {
    private val base = DrinkEntry("d1", "2026-12-10", 1_765_000_000_000, 19_800, "Zero Sparkling Yuzu Orange", false, 250.0,
        status = DRINK_SYNCED)

    @Test fun `DH-42 a synced drink shows no status text, only the glyph state`() {
        assertEquals(DrinkSyncDisplay.Synced, drinkSyncDisplay(base, hydrationSync = true))
        assertEquals(DrinkSyncDisplay.None, drinkSyncDisplay(base.copy(status = DRINK_LOCAL), hydrationSync = false))
    }

    @Test fun `DH-42 pending failed and paused drinks keep their words, Retry only with sync on`() {
        val pending = drinkSyncDisplay(base.copy(status = DRINK_PENDING), true) as DrinkSyncDisplay.Line
        assertEquals("Health Connect update pending", pending.text)
        assertEquals(ActivityStatus.WAITING, pending.status)
        assertTrue(pending.retry)
        val failed = drinkSyncDisplay(base.copy(status = DRINK_PENDING, syncError = "Health Connect permission not granted"), true) as DrinkSyncDisplay.Line
        assertEquals("Health Connect permission not granted", failed.text)
        assertEquals(ActivityStatus.FAILED, failed.status)
        val paused = drinkSyncDisplay(base.copy(status = DRINK_DELETING), false) as DrinkSyncDisplay.Line
        assertEquals("Health Connect update paused", paused.text)
        assertEquals(false, paused.retry)
    }

    @Test fun `DH-40 DH-41 the card description reads name, volume, time, source, link and sync in order`() {
        val linked = base.copy(foodEntryId = "food")
        assertEquals("Zero Sparkling Yuzu Orange, 250 millilitres, 11:16, Ahaarly, linked to Food log, synced to Health Connect",
            drinkCardDescription(linked, DrinkSyncDisplay.Synced))
    }
}
