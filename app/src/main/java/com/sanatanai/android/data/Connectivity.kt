package com.sanatanai.android.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the phone has a network to reach the internet with. */
class Connectivity(context: Context) {
    private val manager = checkNotNull(context.applicationContext.getSystemService(ConnectivityManager::class.java))

    private val _online = MutableStateFlow(
        manager.activeNetwork?.let { manager.getNetworkCapabilities(it) }
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
    )
    val online: StateFlow<Boolean> = _online.asStateFlow()

    init {
        // For as long as the app runs, so it is never unregistered.
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _online.value = true
                }

                override fun onLost(network: Network) {
                    _online.value = false
                }
            },
        )
    }
}
