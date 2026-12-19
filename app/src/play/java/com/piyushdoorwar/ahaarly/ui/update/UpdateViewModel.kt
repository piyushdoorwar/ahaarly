package com.piyushdoorwar.ahaarly.ui.update

import android.app.Application
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.core.update.PlayFlowResult
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateCopy
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateFlow
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateRoute
import com.piyushdoorwar.ahaarly.core.update.PlayUpdateState
import com.piyushdoorwar.ahaarly.data.update.PlayUpdateClient
import com.piyushdoorwar.ahaarly.data.update.PlayUpdateStore
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** UP-13: Play's in-app update for the `play` flavor, plus the server's required-version gate (UP-10). */
class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val telemetry = container.telemetry
    private val backendVersion = container.backendVersion
    val version: String = container.versionName ?: "Unknown version"
    val required = backendVersion.required.stateIn(viewModelScope, SharingStarted.Eagerly,
        backendVersion.currentRequirement())

    private val client = PlayUpdateClient(app)
    private val flow = PlayUpdateFlow(client, PlayUpdateStore(app),
        onEvent = { detail -> telemetry.recordFeature("update_action", "update", detail = detail) })
    private val stopListening = client.listen(flow::onInstallState)

    val state: StateFlow<PlayUpdateState> = flow.state
    val banner: StateFlow<PlayUpdateState> = flow.banner.stateIn(viewModelScope, SharingStarted.Eagerly, PlayUpdateState.Idle)
    val checking: StateFlow<Boolean> = flow.checking

    /** UP-13 5: the Version row status beneath the installed version. */
    val status: StateFlow<String?> = combine(flow.state, flow.checked, flow.checking, flow.checkError) { s, checked, busy, error ->
        PlayUpdateCopy.status(s, checked, busy, error)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch { flow.check(manual = false) }
    }

    fun onResume() {
        viewModelScope.launch { flow.check(manual = false) }
    }

    fun checkManually() {
        viewModelScope.launch { flow.check(manual = true) }
    }

    fun update(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        viewModelScope.launch { flow.update { type -> client.start(type, launcher) } }
    }

    fun later() {
        viewModelScope.launch { flow.later() }
    }

    fun restart() = flow.restart()

    fun onFlowResult(resultCode: Int) = flow.onFlowResult(PlayFlowResult.fromCode(resultCode))

    /** UP-13 4: Play's immediate update, or the Play listing when Play cannot offer one. */
    fun updateRequired(launcher: ActivityResultLauncher<IntentSenderRequest>, openListing: () -> Unit) {
        viewModelScope.launch {
            if (flow.required { type -> client.start(type, launcher) } == PlayUpdateRoute.LISTING) openListing()
        }
    }

    fun playStoreIntent(): Intent = Intent(Intent.ACTION_VIEW,
        "https://play.google.com/store/apps/details?id=com.piyushdoorwar.ahaarly".toUri())

    override fun onCleared() {
        stopListening()
    }
}
