package com.piyushdoorwar.ahaarly.core.model

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordIdsTest {
    @Test
    fun `PB-14 new record IDs are distinct UUIDv7 strings`() {
        val ids = List(1_000) { RecordIds.new() }
        assertEquals(ids.size, ids.toSet().size)
        ids.forEach { id ->
            val parsed = UUID.fromString(id)
            assertEquals(id, parsed.toString())
            assertEquals(7, parsed.version())
            assertEquals(2, parsed.variant())
        }
    }
}
