package com.piyushdoorwar.ahaarly.ui.day

import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class DrinkProposalValidationTest {
    private val now = Instant.parse("2026-12-13T12:00:00Z")
    private val row = DrinkEntry("drink", "2026-12-12", Instant.parse("2026-12-12T10:30:45Z").toEpochMilli(),
        0, "Water", true, 250.0)
    private fun validate(amount: String = "250", date: String = row.date, time: String = "10:30", source: DrinkEntry = row) =
        validateDrinkProposalEdit(source, amount, date, time, now, ZoneOffset.UTC)

    @Test fun `CF-04a LK-27 invalid inputs have actionable reasons and corrections preserve original precision`() {
        for (amount in listOf("", "0", "-1", "Infinity", "100001"))
            assertEquals(DrinkProposalIssue.AMOUNT, validate(amount).issue)
        assertEquals(DrinkProposalIssue.DATE, validate(date = "2026-02-30").issue)
        assertEquals(DrinkProposalIssue.TIME, validate(time = "24:00").issue)
        assertEquals(DrinkProposalIssue.FUTURE, validate(date = "2026-12-13", time = "03:00").issue)
        val valid = validate("250,5").entry!!
        assertEquals(250.5, valid.volumeMl, 1e-9)
        assertEquals(row.consumedAt, valid.consumedAt)
        assertNotNull(validate("100000").entry)
        assertEquals(Instant.parse("2026-12-13T03:00:00Z").toEpochMilli(), validate(time = "03:00").entry!!.consumedAt)
    }

    @Test fun `CF-04a linked drink keeps the food time and date`() {
        val linked = row.copy(foodEntryId = "food")
        val valid = validate("500", "invalid", "invalid", linked).entry!!
        assertEquals(linked.copy(volumeMl = 500.0), valid)
    }
}
