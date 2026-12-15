package com.piyushdoorwar.ahaarly.core.telemetry

import org.junit.Assert.*
import org.junit.Test

class WriteAttemptAuditTest {
    @Test fun `targeted edit matching state is not a verified operation receipt`() {
        for (outcome in listOf("acknowledged", "already_matches", "receipt_conflict", "uncertain")) {
            val audit = requireNotNull(writeAttemptAudit("my_food_edit", outcome))
            assertEquals(0, audit.checked)
            assertEquals(1, audit.unobserved)
            assertEquals(0, audit.reconciled)
            assertNotNull(audit.sanitized())
        }
        assertNull(writeAttemptAudit("my_food_edit", "reconciled"))
    }

    @Test fun `local acknowledgement is not post-write verification`() {
        val committed = requireNotNull(writeAttemptAudit("my_food_save", "acknowledged"))
        assertEquals(0, committed.checked)
        assertEquals(1, committed.unobserved)
        assertNotNull(committed.sanitized())
        val matched = requireNotNull(writeAttemptAudit("my_food_save", "reconciled"))
        assertEquals(1, matched.checked)
        assertEquals(1, matched.reconciled)
        assertNotNull(matched.sanitized())
        assertNull(matched.copy(duplicates = 1).sanitized())
        val conflict = requireNotNull(writeAttemptAudit("my_food_save", "receipt_conflict"))
        assertEquals(1, conflict.conflicts)
        assertEquals(1, conflict.unobserved)
        assertNotNull(conflict.sanitized())
    }

    @Test fun `remote outcomes are unobserved for duplicate identity and limited to fixed categories`() {
        for (outcome in listOf("acknowledged", "already_listed", "blocked", "retry_pending", "receipt_conflict", "uncertain")) {
            val audit = requireNotNull(writeAttemptAudit("catalog_delivery", outcome))
            assertEquals(0, audit.checked)
            assertEquals(1, audit.unobserved)
            assertNotNull(audit.sanitized())
            assertNull(audit.copy(checked = 1, unobserved = 0).sanitized())
        }
        assertNull(writeAttemptAudit("catalog_delivery", "reconciled"))
        assertNull(writeAttemptAudit("my_food_save", "private"))
        assertNull(WriteAuditSummary(1, 0, 0, outcome = "acknowledged").sanitized())
        assertNotNull(WriteAuditSummary(1, 0, 0).sanitized())
    }
}
