package com.piyushdoorwar.ahaarly.ui.settings

import com.piyushdoorwar.ahaarly.core.dashboard.DashboardSource
import com.piyushdoorwar.ahaarly.core.lookup.HealthKind

/** A preference whose write ST-21 tracks; [label] completes "Couldn't save ...". */
interface PreferenceKey {
    val label: String
}

/** ST-21 / LK-19: one durable preference mutation at a time, retaining per-control errors. */
enum class SettingsPreference(override val label: String) : PreferenceKey {
    PHOTO_RETENTION("photo retention"), GLASS_SIZE("glass size"),
    PACKAGED_FOODS("packaged-food saving"), MEAL_SUGGESTION("meal suggestions"),
    CATALOG_SHARING("catalog sharing"), DIAGNOSTICS("diagnostics"), LABEL_INSIGHTS("label insights"),
    THEME("theme"), APP_LOCK("app lock"), RECENTS_PREVIEW("recent apps preview"), WATER_REMINDER("water reminders"),
}

/** LK-31: the Health Connect screen's switches, one key for each switch. */
data class HealthSwitchPreference(val id: String, override val label: String) : PreferenceKey {
    companion object {
        val DRINK_SYNC = HealthSwitchPreference("drink_sync", "drink sync")

        fun source(source: DashboardSource) = HealthSwitchPreference("source_${source.name}", when (source) {
            DashboardSource.NUTRITION -> "nutrition from other apps"
            DashboardSource.HYDRATION -> "drinks from other apps"
            DashboardSource.STEPS -> "dashboard steps"
        })

        fun shared(kind: HealthKind) = HealthSwitchPreference("shared_${kind.key}", "${kind.label.lowercase()} sharing")
    }
}

data class PreferenceWriteFailure(val message: String, val cleanupPending: Boolean = false)

data class PreferenceWriteFeedback(
    val active: PreferenceKey? = null,
    val optOutPersisted: Boolean = false,
    val failures: Map<PreferenceKey, PreferenceWriteFailure> = emptyMap(),
) {
    fun canEdit(key: PreferenceKey) = active == null && failures[key]?.cleanupPending != true
    fun start(key: PreferenceKey, retry: Boolean = false): PreferenceWriteFeedback {
        val failure = failures[key]
        if (active != null || (retry && failure == null) || (!retry && failure?.cleanupPending == true)) return this
        return copy(active = key, optOutPersisted = failure?.cleanupPending == true, failures = failures - key)
    }

    fun persisted(key: PreferenceKey) = if (active == key) copy(optOutPersisted = true) else this

    fun fail(key: PreferenceKey): PreferenceWriteFeedback {
        if (active != key) return this
        val failure = if (optOutPersisted)
            PreferenceWriteFailure("Turned off, but cleanup couldn't finish. Retry before turning it on again.", true)
        else PreferenceWriteFailure("Couldn't save ${key.label}. Try again.")
        return copy(active = null, optOutPersisted = false, failures = failures + (key to failure))
    }

    fun succeed(key: PreferenceKey) = if (active == key)
        copy(active = null, optOutPersisted = false, failures = failures - key) else this
}
