package com.piyushdoorwar.ahaarly.core.telemetry

/** OB-L7: a bounded, local read plan. Neither OS timestamps nor process IDs enter telemetry. */
internal object ExitHistory {
    const val MAX_RECORDS = 64
    private val releaseVersion = Regex("[0-9]{1,10}\\.[0-9]{1,10}\\.[0-9]{1,10}")
    private const val PREFIX = "ahaarly-exit-v1"

    enum class Kind(val eventName: String) {
        ANR("anr_exit"), LOW_MEMORY("low_memory_exit"), OTHER("")
    }

    data class Record(val timestamp: Long, val processId: Int, val kind: Kind, val summary: ByteArray?)
    data class Read(val checkpoint: Long, val events: List<TelemetryEvent>)
    private data class Dimension(val name: String, val version: String, val screen: String)

    fun isVersion(value: String): Boolean = value == "unknown" || releaseVersion.matches(value)

    fun summary(version: String, screen: String): ByteArray {
        val safeVersion = version.takeIf(::isVersion) ?: "unknown"
        val safeScreen = screen.takeIf { it in TelemetryScrubber.allowedScreens } ?: "app"
        return "$PREFIX|$safeVersion|$safeScreen".encodeToByteArray()
    }

    private fun dimensions(record: Record): Dimension {
        val fields = record.summary?.takeIf { it.size <= 128 }?.decodeToString()?.split('|')
        if (fields?.size == 3 && fields[0] == PREFIX && isVersion(fields[1]) &&
            fields[2] in TelemetryScrubber.allowedScreens) {
            return Dimension(record.kind.eventName, fields[1], fields[2])
        }
        return Dimension(record.kind.eventName, "unknown", "app")
    }

    fun plan(checkpoint: Long?, now: Long, records: List<Record>): Read {
        // First install, reset, or opt-in establishes a baseline; never backfill pre-consent exits.
        if (checkpoint == null || checkpoint <= 0) return Read(now, emptyList())
        val fresh = records.take(MAX_RECORDS)
            .filter { it.timestamp > checkpoint && it.timestamp <= now }
            .distinctBy { it.timestamp to it.processId }
        val events = fresh.filter { it.kind != Kind.OTHER }.groupingBy(::dimensions).eachCount()
            .map { (d, count) ->
                TelemetryEvent("process_exit", d.name, screen = d.screen,
                    count = count, exitVersion = d.version)
            }
        return Read(fresh.maxOfOrNull { it.timestamp } ?: checkpoint, events)
    }
}
