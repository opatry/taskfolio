/*
 * Copyright (c) 2025 Olivier Patry
 *
 * Permission is hereby granted, free of charge, to any person obtaining
 * a copy of this software and associated documentation files (the "Software"),
 * to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense,
 * and/or sell copies of the Software, and to permit persons to whom the Software
 * is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY
 * CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
 * TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE
 * OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package net.opatry.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.annotation.RequiresPermission
import androidx.core.content.getSystemService
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

private lateinit var appContext: Context

fun initNetworkMonitor(context: Context) {
    appContext = context.applicationContext
}

/**
 * Only networks on which the system could reach the Internet count, a Wi-Fi without Internet access doesn't.
 *
 * VPNs are ignored: they can stay connected without any network below them (in airplane mode for instance).
 */
@RequiresPermission(android.Manifest.permission.ACCESS_NETWORK_STATE)
actual fun networkStateFlow(): Flow<Boolean> = callbackFlow {
    val connectivityService = requireNotNull(appContext.getSystemService<ConnectivityManager>())

    // callbacks are called on another thread
    val lock = Any()
    val availableNetworks = mutableSetOf<Network>()
    var isNotified = false

    fun updateNetworks(update: MutableSet<Network>.() -> Unit) {
        synchronized(lock) {
            isNotified = true
            availableNetworks.update()
            trySend(availableNetworks.isNotEmpty())
        }
    }

    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = updateNetworks { add(network) }
        override fun onLost(network: Network) = updateNetworks { remove(network) }
    }

    val networkRequest = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        .build()

    connectivityService.registerNetworkCallback(networkRequest, callback)

    // the callback is called for the networks already connected, but not when there is none
    val hasInternet = connectivityService.hasInternetNetwork()
    synchronized(lock) {
        if (!isNotified) {
            trySend(hasInternet)
        }
    }

    awaitClose { connectivityService.unregisterNetworkCallback(callback) }
}.distinctUntilChanged()

@RequiresPermission(android.Manifest.permission.ACCESS_NETWORK_STATE)
private fun ConnectivityManager.hasInternetNetwork(): Boolean {
    // the active network is the VPN when there is one, it doesn't tell about the networks below
    @Suppress("DEPRECATION")
    return allNetworks.mapNotNull(::getNetworkCapabilities).any { capabilities ->
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
    }
}
