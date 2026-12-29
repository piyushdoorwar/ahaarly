package com.piyushdoorwar.ahaarly.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** LT-16, UC-28: whether the phone has a network that offers the internet. Not a promise that a request will work. */
internal fun hasNetwork(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
    return manager.getNetworkCapabilities(manager.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}
