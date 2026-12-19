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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** UP-14: every newer Play version must be installed before use; the server gate stays (UP-10). */
class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val telemetry = container.telemetry
    private val backendVersion = container.backendVersion
    val version: String = container.versionName ?: "Unknown version"
    val required = backendVersion.required.stateIn(viewModelScope, SharingStarted.Eagerly,
        backendVersion.currentRequirement())

    private val client = PlayUpdateClient(app)
    private val flow = PlayUpdateFlow(client,
        onEvent = { detail -> telemetry.recordFeature("update_action", "update", detail = detail) })

    val state: StateFlow<PlayUpdateState> = flow.state
    val checking: StateFlow<Boolean> = flow.checking

    /** UP-14 5: the Version row status beneath the installed version. */
    val status: StateFlow<String?> = combine(flow.state, flow.checked, flow.checking, flow.checkError) { s, checked, busy, error ->
        PlayUpdateCopy.status(s, checked, busy, error)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** UP-14 1: MainActivity calls this on every start and return to the foreground. */
    fun onResume() {
        viewModelScope.launch { flow.check(manual = false) }
    }

    fun checkManually() {
        viewModelScope.launch { flow.check(manual = true) }
    }

    /** UP-14 3 and UP-13 4: Play's full-screen update, or the Play listing when Play cannot offer it. */
    fun update(launcher: ActivityResultLauncher<IntentSenderRequest>, serverRequired: Boolean, openListing: () -> Unit) {
        viewModelScope.launch {
            if (flow.update(serverRequired) { type -> client.start(type, launcher) } == PlayUpdateRoute.LISTING) openListing()
        }
    }

    fun onFlowResult(resultCode: Int) = flow.onFlowResult(PlayFlowResult.fromCode(resultCode))

    fun playStoreIntent(): Intent = Intent(Intent.ACTION_VIEW,
        "https://play.google.com/store/apps/details?id=com.piyushdoorwar.ahaarly".toUri())
}
