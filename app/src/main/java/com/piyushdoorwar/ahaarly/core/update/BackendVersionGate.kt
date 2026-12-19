package com.piyushdoorwar.ahaarly.core.update

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class UpdateRequirement(val minimum: AppVersion?) {
    fun accepts(version: AppVersion) = minimum == null || version >= minimum
}

/**
 * UP-10, UP-12: an API `426` requires an update. The app no longer reads the release manifest,
 * so the live rejection is the only trigger; the strictest minimum seen wins.
 */
class BackendVersionGate(@Suppress("UNUSED_PARAMETER") installedVersion: String?) {
    private val state = MutableStateFlow<UpdateRequirement?>(null)
    val required = state.asStateFlow()

    fun currentRequirement() = state.value

    fun rejected(minimum: AppVersion?) {
        state.update {
            val strictest = listOfNotNull(it?.minimum, minimum).maxOrNull()
            UpdateRequirement(strictest)
        }
    }
}
