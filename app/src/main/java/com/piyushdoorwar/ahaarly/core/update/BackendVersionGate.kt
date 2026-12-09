package com.piyushdoorwar.ahaarly.core.update

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

data class UpdateRequirement(val minimum: AppVersion?) {
    fun accepts(version: AppVersion) = minimum == null || version >= minimum
}

/** UP-10: both the cached manifest and a live 426 can require an update. */
class BackendVersionGate(installedVersion: String?) {
    private val installed = AppVersion.parse(installedVersion)
    private val state = MutableStateFlow(VersionState())
    val required = state.map { it.updateRequirement() }.distinctUntilChanged()

    fun currentRequirement() = state.value.updateRequirement()

    fun readManifest(minimum: AppVersion?) {
        state.update { it.copy(manifestMinimum = minimum) }
    }

    fun rejected(minimum: AppVersion?) {
        state.update {
            val strictest = listOfNotNull(it.rejection?.minimum, minimum).maxOrNull()
            it.copy(rejection = UpdateRequirement(strictest))
        }
    }

    private fun VersionState.updateRequirement(): UpdateRequirement? {
        val manifestFloor = manifestMinimum?.takeIf { installed != null && installed < it }
        val minimum = listOfNotNull(manifestFloor, rejection?.minimum).maxOrNull()
        return if (minimum != null || rejection != null) UpdateRequirement(minimum) else null
    }

    private data class VersionState(val manifestMinimum: AppVersion? = null, val rejection: UpdateRequirement? = null)
}
