package com.piyushdoorwar.ahaarly.core.model

import kotlin.uuid.Uuid

/**
 * PB-14: new record IDs are UUIDv7 strings. Older rows keep their v4 IDs, so code never
 * reads a time or an order from an ID. Anonymous or secret values stay random v4.
 */
object RecordIds {
    fun new(): String = Uuid.generateV7().toString()
}
