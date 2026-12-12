package com.piyushdoorwar.ahaarly.ui.foods

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FoodDeleteAttemptTest {
    @Test fun MF_16_confirm_locks_duplicate_and_different_target_actions() {
        val review = FoodDeleteAttempt("a", "Milk")
        assertTrue(review.canDismiss("a"))
        assertFalse(review.canDismiss("b"))
        assertNull(review.begin("b"))
        val deleting = requireNotNull(review.begin("a"))
        assertTrue(deleting.deleting)
        assertNull(deleting.begin("a"))
        assertFalse(deleting.canDismiss("a"))
    }

    @Test fun MF_16_failure_retains_target_and_retry_succeeds() = runBlocking {
        val deleting = requireNotNull(FoodDeleteAttempt("a", "Milk").begin("a"))
        val failed = deleting.execute { throw IllegalStateException("disk") }
        assertEquals("a", failed.id)
        assertEquals("Milk", failed.label)
        assertFalse(failed.deleting)
        assertFalse(failed.deleted)
        assertNotNull(failed.error)
        assertTrue(failed.canDismiss("a"))
        val retry = requireNotNull(failed.begin("a"))
        assertNull(retry.error)
        val done = retry.execute { assertEquals("a", it) }
        assertTrue(done.deleted)
        assertFalse(done.deleting)
        assertNull(done.error)
        assertNull(done.begin("a"))
        assertTrue(done.canDismiss("a"))
        assertFalse(done.canDismiss("b"))
    }

    @Test fun MF_16_already_absent_food_is_success_and_cancellation_propagates() = runBlocking {
        val deleting = requireNotNull(FoodDeleteAttempt("a", "Milk").begin("a"))
        assertTrue(deleting.execute { }.deleted)
        try {
            deleting.execute { throw CancellationException("cancel") }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            // Expected.
        }
    }
}
