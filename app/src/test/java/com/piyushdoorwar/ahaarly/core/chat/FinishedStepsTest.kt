package com.piyushdoorwar.ahaarly.core.chat

import com.piyushdoorwar.ahaarly.core.lookup.Lookups
import org.junit.Assert.assertEquals
import org.junit.Test

class FinishedStepsTest {
    @Test fun `LK-10 repeats of a lookup are grouped and failed attempts stay visible`() {
        val savedFoods = FinishedStep(Lookups.SEARCH_MY_FOODS)
        val foodLog = FinishedStep(Lookups.FOOD_LOG)
        val failed = savedFoods.copy(failed = true)
        val grouped = groupFinishedSteps(listOf(savedFoods, foodLog, savedFoods, failed))

        assertEquals(listOf(savedFoods to 2, foodLog to 1, failed to 1), grouped.toList())
    }
}
