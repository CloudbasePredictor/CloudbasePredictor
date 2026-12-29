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
        val callback = shadowOf(connectivity).networkCallbacks.single()

        fun expectAfter(expected: List<Boolean>, change: () -> Unit) {
            states.clear()
            change()
            runCurrent()
            assertEquals(expected, states)
        }
        expectAfter(emptyList()) { callback.onCapabilitiesChanged(network, capabilities(isChecked = false)) }
        expectAfter(listOf(true)) { callback.onCapabilitiesChanged(network, capabilities(isChecked = true)) }
        // Another network that takes over at once is no loss.
        expectAfter(emptyList()) {
            callback.onAvailable(network)
            callback.onCapabilitiesChanged(network, capabilities(isChecked = true))
        }
        expectAfter(listOf(false)) { callback.onBlockedStatusChanged(network, true) }
        expectAfter(listOf(true)) { callback.onBlockedStatusChanged(network, false) }
        expectAfter(listOf(false)) { callback.onLost(network) }

        watching.cancelAndJoin()
        assertEquals(emptySet<Any>(), shadowOf(connectivity).networkCallbacks)
    }

    @Test
    fun aNetworkThatIsAlreadyThereIsOnlineFromTheStart() = runTest {
        shadowOf(connectivity).setNetworkCapabilities(network, capabilities(isChecked = true))
        val states = mutableListOf<Boolean>()
        backgroundScope.launch { AndroidNetworkConnection(context).isOnline().collect { states += it } }
        runCurrent()

        assertEquals(listOf(true), states)
    }

    private fun capabilities(isChecked: Boolean): NetworkCapabilities =
        ShadowNetworkCapabilities.newInstance().also {
            shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (isChecked) shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
}
