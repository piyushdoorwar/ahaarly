package com.piyushdoorwar.ahaarly.ui.update

import android.app.Application
import android.content.Intent
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

/**
 * UP-12: the site APK has no in-app update. It keeps the Version row and the server's
 * required-version notice (UP-10), which opens ahaarly.com where the download is.
 */
class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AhaarlyApp).container
    private val backendVersion = container.backendVersion
    val version: String = container.versionName ?: "Unknown version"
    val required = backendVersion.required.stateIn(viewModelScope, SharingStarted.Eagerly,
        backendVersion.currentRequirement())

    fun onResume() = Unit

    fun siteIntent(): Intent = Intent(Intent.ACTION_VIEW, "https://ahaarly.com/".toUri())
}
