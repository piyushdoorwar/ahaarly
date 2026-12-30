package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.model.FoodPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalorieGoalFieldsTest {
    @Test fun `CG-16a weight takes 30 to 250 kg with at most one decimal`() {
        assertNull(weightIssue(""))
        assertNull(weightIssue("75"))
        assertNull(weightIssue("75.4"))
        assertNull(weightIssue("75,4"))
        assertNull(weightIssue("30"))
        assertNull(weightIssue("250"))
        listOf("29.9", "250.1", "75.45", "abc", "-70", "1e2").forEach {
            assertEquals(it, "Enter a weight between 30 and 250 kg, with at most one decimal", weightIssue(it))
        }
        assertEquals(75.4, parseMeasure("75,4")!!, 0.0)
    }

    @Test fun `CG-16a height takes 120 to 230 cm, whole or one decimal`() {
        assertNull(heightIssue(""))
        assertNull(heightIssue("175"))
        assertNull(heightIssue("175.5"))
        listOf("119.9", "230.5", "175.55", "x").forEach {
            assertEquals(it, "Enter a height between 120 and 230 cm, with at most one decimal", heightIssue(it))
        }
        assertEquals("175", measureText(175.0))
        assertEquals("175.5", measureText(175.5))
        assertEquals("75", measureText(75.0))
    }

    @Test fun `CG-16a the Personal information summary does not show weight or height`() {
        val sums = profileSummaries("1990", "female", "lose", "", "", "", "", FoodPreferences())
        assertEquals("Born 1990 · Lose weight · Female", sums.personal)
    }

    @Test fun `PR-17 CG-11 the Daily targets summary shows the automatic number unmarked (UC-35)`() {
        val auto = profileSummaries("", null, null, "2000", "90", "", "", FoodPreferences(), automatic = true, automaticKcal = 1940)
        assertEquals("1,940 kcal · 90 g protein", auto.targets)
        val pending = profileSummaries("", null, null, "2000", "", "", "", FoodPreferences(), automatic = true)
        assertEquals("Not set", pending.targets)
    }
}
