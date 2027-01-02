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
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import androidx.core.content.getSystemService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo
import kotlin.test.assertEquals

@Suppress("DEPRECATION")
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NetworkStateFlowTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val connectivity = requireNotNull(context.getSystemService<ConnectivityManager>())

    @Before
    fun setUp() {
        initNetworkMonitor(context)
        shadowOf(connectivity).clearAllNetworks()
        shadowOf(connectivity).setActiveNetworkInfo(null)
    }

    @Test
    fun `Given no network, Then network is unavailable`() = runTest {
        assertEquals(listOf(false), collectStates())
    }

    @Test
    fun `Given only a VPN is connected, Then network is unavailable`() = runTest {
        connect(ConnectivityManager.TYPE_VPN)

        assertEquals(listOf(false), collectStates())
    }

    @Test
    fun `Given Wi-Fi below a VPN, When Wi-Fi is lost, Then network is unavailable even for a new collector`() = runTest {
        connect(ConnectivityManager.TYPE_VPN)
        val wifi = connect(ConnectivityManager.TYPE_WIFI)
        val states = collectStates()
        notifyAvailable(wifi)

        lose(wifi)

        assertEquals(listOf(true, false), states)
        assertEquals(listOf(false), collectStates())
    }

    @Test
    fun `Given Wi-Fi and mobile data, When only Wi-Fi is lost, Then network stays available`() = runTest {
        val wifi = connect(ConnectivityManager.TYPE_WIFI)
        val mobile = connect(ConnectivityManager.TYPE_MOBILE)
        val states = collectStates()
        notifyAvailable(wifi)
        notifyAvailable(mobile)

        lose(wifi)
        assertEquals(listOf(true), states)

        lose(mobile)
        assertEquals(listOf(true, false), states)
    }

    @Test
    fun `Given no network, When a network connects, Then network is available`() = runTest {
        val states = collectStates()

        notifyAvailable(connect(ConnectivityManager.TYPE_WIFI))

        assertEquals(listOf(false, true), states)
    }

    private fun TestScope.collectStates(): List<Boolean> = mutableListOf<Boolean>().also { states ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            networkStateFlow().toList(states)
        }
    }

    /** Connects a network, which becomes the active one. The shadow identifies the active network by its type. */
    private fun connect(type: Int): Network {
        val network = ShadowNetwork.newInstance(type)
        val info = ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, type, 0, true, NetworkInfo.State.CONNECTED)
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (type == ConnectivityManager.TYPE_VPN) {
            shadowOf(capabilities).removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        } else {
            shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
        with(shadowOf(connectivity)) {
            addNetwork(network, info)
            setNetworkCapabilities(network, capabilities)
            setActiveNetworkInfo(info)
        }
        return network
    }

    /** The system only notifies about networks matching the request, never the VPN. */
    private fun notifyAvailable(network: Network) {
        shadowOf(connectivity).networkCallbacks.forEach { it.onAvailable(network) }
    }

    /** The VPN, if any, stays connected and becomes the active network. */
    private fun lose(network: Network) {
        with(shadowOf(connectivity)) {
            removeNetwork(network)
            setActiveNetworkInfo(connectivity.allNetworks.firstOrNull()?.let(connectivity::getNetworkInfo))
            networkCallbacks.toList().forEach { it.onLost(network) }
        }
    }
}
