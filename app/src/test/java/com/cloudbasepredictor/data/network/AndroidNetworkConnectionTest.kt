package com.cloudbasepredictor.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidNetworkConnectionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val network: Network = requireNotNull(connectivity.activeNetwork)

    @Test
    fun onlyACheckedNetworkThatTheAppMayUseIsOnline() = runTest {
        shadowOf(connectivity).setNetworkCapabilities(network, capabilities(isChecked = false))
        val states = mutableListOf<Boolean>()
        val watching = launch { AndroidNetworkConnection(context).isOnline().collect { states += it } }
        runCurrent()
        assertEquals(listOf(false), states)

        fun expectAfter(expected: List<Boolean>, change: () -> Unit) {
            states.clear()
            change()
            runCurrent()
            assertEquals(expected, states)
        }
        expectAfter(emptyList()) { callbacks { onCapabilitiesChanged(network, capabilities(isChecked = false)) } }
        expectAfter(listOf(true)) { callbacks { onCapabilitiesChanged(network, capabilities(isChecked = true)) } }
        // Another network that takes over at once is no loss.
        expectAfter(emptyList()) {
            callbacks { onAvailable(network) }
            callbacks { onCapabilitiesChanged(network, capabilities(isChecked = true)) }
        }
        expectAfter(listOf(false)) { callbacks { onBlockedStatusChanged(network, true) } }
        expectAfter(listOf(true)) { callbacks { onBlockedStatusChanged(network, false) } }
        expectAfter(listOf(false)) { callbacks { onLost(network) } }

        watching.cancelAndJoin()
        assertEquals(emptySet<Any>(), shadowOf(connectivity).networkCallbacks)
    }

    @Test
    fun aNetworkThatIsAlreadyThereIsOnlineFromTheStart() = runTest {
        shadowOf(connectivity).setNetworkCapabilities(network, capabilities(isChecked = true))
        val states = mutableListOf<Boolean>()
        backgroundScope.launch { AndroidNetworkConnection(context).isOnline().collect { states += it } }
        runCurrent()
        callbacks { onCapabilitiesChanged(network, capabilities(isChecked = true)) }
        runCurrent()

        assertEquals(listOf(true), states)
    }

    /** Android takes a VPN for checked also while no network carries it. */
    @Test
    fun aVpnIsOnlineOnlyWithANetworkBelowIt() {
        val states = mutableListOf<Boolean>()
        val watch = NetworkWatch { states += it }
        val vpn = capabilities(isChecked = true).also {
            shadowOf(it).removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
        fun expectAfter(expected: List<Boolean>, change: () -> Unit) {
            states.clear()
            change()
            assertEquals(expected, states)
        }
        expectAfter(emptyList()) { watch.belowVpn.onAvailable(network) }
        expectAfter(listOf(true)) { watch.default.onCapabilitiesChanged(network, vpn) }
        expectAfter(listOf(false)) { watch.belowVpn.onLost(network) }
        expectAfter(listOf(true)) { watch.belowVpn.onAvailable(network) }
        expectAfter(listOf(false)) { watch.default.onBlockedStatusChanged(network, true) }
    }

    /** Where Android's own check is blocked, a VPN over that network can still work. */
    @Test
    fun aNetworkThatIsNotCheckedCanCarryAVpn() {
        val request = AndroidNetworkConnection.NETWORK_BELOW_VPN

        assertFalse(request.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        assertTrue(request.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
        assertTrue("another VPN is no network below", request.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))
    }

    /** Tells each registered callback of a change. */
    private fun callbacks(change: ConnectivityManager.NetworkCallback.() -> Unit) =
        shadowOf(connectivity).networkCallbacks.toList().forEach(change)

    private fun capabilities(isChecked: Boolean): NetworkCapabilities =
        ShadowNetworkCapabilities.newInstance().also {
            shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            if (isChecked) shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
}
