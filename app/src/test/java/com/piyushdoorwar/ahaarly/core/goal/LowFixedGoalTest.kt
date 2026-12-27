package com.piyushdoorwar.ahaarly.core.goal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LowFixedGoalTest {
    @Test fun `CG-29 a Fixed goal below the floor for the sex gets one line of care`() {
        for ((sex, floor) in listOf("female" to 1200, "male" to 1500, null to 1200, "other" to 1200)) {
            assertEquals("$sex", CalorieGoal.LOW_FIXED_NOTE, CalorieGoal.lowFixedNote("${floor - 1}", sex))
            assertEquals("$sex", CalorieGoal.LOW_FIXED_NOTE, CalorieGoal.lowFixedNote(" 500 ", sex))
            assertNull("$sex", CalorieGoal.lowFixedNote("$floor", sex))
            assertNull("$sex", CalorieGoal.lowFixedNote("${floor + 1}", sex))
        }
    }

    @Test fun `CG-29 a value the field refuses shows its own error and no care line`() {
        listOf("499", "0", "", "abc", "12.5", "-900").forEach { assertNull(it, CalorieGoal.lowFixedNote(it, "male")) }
    }
}
