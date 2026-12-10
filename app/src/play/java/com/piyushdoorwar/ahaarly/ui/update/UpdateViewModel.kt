package com.piyushdoorwar.ahaarly.ui.update

import android.app.Application
import android.content.Intent
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** UP-09: Play manages updates; only the backend's required-version gate remains. */
class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val backendVersion = container.backendVersion
    val supportsSelfUpdate = false
    val required = backendVersion.required.stateIn(viewModelScope, SharingStarted.Eagerly,
        backendVersion.currentRequirement())
    val banner: StateFlow<UpdateUiState> = MutableStateFlow(UpdateUiState.Hidden)
    val about: StateFlow<UpdateAbout> = MutableStateFlow(
        UpdateAbout(version = container.versionName ?: "Unknown version", automatic = false),
    )
    fun update() = Unit
    fun later() = Unit
    fun onResume() = Unit

    fun playStoreIntent(): Intent = Intent(Intent.ACTION_VIEW,
        "https://play.google.com/store/apps/details?id=com.piyushdoorwar.ahaarly".toUri())
    fun permissionSettingsIntent(): Intent = playStoreIntent()
}
