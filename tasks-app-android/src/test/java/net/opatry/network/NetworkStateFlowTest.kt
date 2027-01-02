/*
 * Copyright (c) 2027 Olivier Patry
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
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.ConnectivityManager.NetworkCallback
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NetworkStateFlowTest {
    private val system = FakeNetworks()

    @Before
    fun setUp() {
        initNetworkMonitor(system.context)
    }

    @After
    fun tearDown() {
        initNetworkMonitor(RuntimeEnvironment.getApplication())
    }

    @Test
    fun `Given no network, Then network is unavailable`() = runTest {
        assertEquals(listOf(false), collectStates())
    }

    @Test
    fun `Given only a VPN is connected, Then network is unavailable`() = runTest {
        system.connect(VPN, isVpn = true)

        assertEquals(listOf(false), collectStates())
    }

    @Test
    fun `Given Wi-Fi below a VPN, When Wi-Fi is lost, Then network is unavailable even for a new collector`() = runTest {
        system.connect(WIFI)
        system.connect(VPN, isVpn = true)
        val states = collectStates()

        system.disconnect(WIFI)

        assertEquals(listOf(true, false), states)
        assertEquals(listOf(false), collectStates())
    }

    @Test
    fun `Given Wi-Fi and mobile data, When only Wi-Fi is lost, Then network stays available`() = runTest {
        system.connect(WIFI)
        system.connect(MOBILE)
        val states = collectStates()

        system.disconnect(WIFI)
        assertEquals(listOf(true), states)

        system.disconnect(MOBILE)
        assertEquals(listOf(true, false), states)
    }

    @Test
    fun `Given no network, When a network connects, Then network is available`() = runTest {
        val states = collectStates()

        system.connect(WIFI)

        assertEquals(listOf(false, true), states)
    }

    @Test
    fun `Given Wi-Fi without Internet access, Then network is unavailable`() = runTest {
        system.connect(WIFI, isValidated = false)

        assertEquals(listOf(false), collectStates())
    }

    @Test
    fun `Given Wi-Fi without Internet access, When access comes back, Then network is available`() = runTest {
        system.connect(WIFI, isValidated = false)
        val states = collectStates()

        system.connect(WIFI, isValidated = true)

        assertEquals(listOf(false, true), states)
    }

    @Test
    fun `Given Wi-Fi, When it stays connected but loses Internet access, Then network is unavailable`() = runTest {
        system.connect(WIFI)
        val states = collectStates()

        system.connect(WIFI, isValidated = false)

        assertEquals(listOf(true, false), states)
    }

    @Test
    fun `Given Wi-Fi without Internet access, When mobile data is connected, Then network is available`() = runTest {
        system.connect(WIFI, isValidated = false)
        system.connect(MOBILE)

        assertEquals(listOf(true), collectStates())
    }

    private fun TestScope.collectStates(): List<Boolean> = mutableListOf<Boolean>().also { states ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            networkStateFlow().toList(states)
        }
    }

    private companion object {
        const val WIFI = 1
        const val MOBILE = 2
        const val VPN = 3
    }
}

/**
 * Like the system, tells each callback about the networks matching its request only. Robolectric ignores the request.
 */
private class FakeNetworks {
    private val networks = linkedMapOf<Network, NetworkCapabilities>()
    private val listeners = mutableListOf<Listener>()

    @Suppress("DEPRECATION")
    private val connectivityManager = mock<ConnectivityManager> {
        on { activeNetwork } doAnswer { networks.keys.lastOrNull() }
        on { allNetworks } doAnswer { networks.keys.toTypedArray() }
        on { getNetworkCapabilities(any()) } doAnswer { networks[it.getArgument<Network>(0)] }
        on { registerNetworkCallback(any<NetworkRequest>(), any<NetworkCallback>()) } doAnswer {
            listeners += Listener(it.getArgument(0), it.getArgument(1))
            notifyListeners()
        }
        on { unregisterNetworkCallback(any<NetworkCallback>()) } doAnswer { invocation ->
            listeners.removeAll { it.callback === invocation.getArgument<NetworkCallback>(0) }
            Unit
        }
    }

    val context: Context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
        override fun getApplicationContext(): Context = this

        override fun getSystemService(name: String): Any? = when (name) {
            CONNECTIVITY_SERVICE -> connectivityManager
            else -> super.getSystemService(name)
        }
    }

    /** Connects a network, or updates it when already connected. */
    fun connect(id: Int, isVpn: Boolean = false, isValidated: Boolean = true) {
        val capabilities = ShadowNetworkCapabilities.newInstance()
        with(shadowOf(capabilities)) {
            // regular networks have the capabilities requested by default, some are hidden in the SDK
            NetworkRequest.Builder().build().capabilities.forEach(::addCapability)
            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (isValidated) addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (isVpn) removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
        networks[ShadowNetwork.newInstance(id)] = capabilities
        notifyListeners()
    }

    fun disconnect(id: Int) {
        networks.remove(ShadowNetwork.newInstance(id))
        notifyListeners()
    }

    private fun notifyListeners() {
        listeners.toList().forEach { listener ->
            val matching = networks.filterValues(listener.request::canBeSatisfiedBy).keys
            val lost = listener.notified - matching
            val available = matching - listener.notified
            listener.notified = matching.toSet()
            lost.forEach(listener.callback::onLost)
            available.forEach(listener.callback::onAvailable)
        }
    }

    private class Listener(val request: NetworkRequest, val callback: NetworkCallback) {
        var notified: Set<Network> = emptySet()
    }
}
