package com.cloudbasepredictor.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import timber.log.Timber

/** Tells whether the device can reach the internet. */
fun interface NetworkConnection {
    /** The state now and each change of it. The network is watched only while this is collected. */
    fun isOnline(): Flow<Boolean>
}

/** Watches the default network of the app; only one that Android has checked for internet access counts. */
class AndroidNetworkConnection @Inject constructor(private val context: Context) : NetworkConnection {
    override fun isOnline(): Flow<Boolean> = callbackFlow {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var hasInternet = false
            private var isBlocked = false

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                hasInternet = networkCapabilities.hasCheckedInternet()
                trySend(hasInternet && !isBlocked)
            }

            /** Android can keep an app off a working network, for example to save the battery. */
            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                isBlocked = blocked
                trySend(hasInternet && !isBlocked)
            }

            /** Not called when another network takes over at once. */
            override fun onLost(network: Network) {
                hasInternet = false
                trySend(false)
            }
        }
        val isRegistered = guarded {
            // Without any network the callback says nothing at first.
            val active = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            trySend(active?.hasCheckedInternet() == true)
            connectivity.registerDefaultNetworkCallback(callback)
        }
        awaitClose { if (isRegistered) guarded { connectivity.unregisterNetworkCallback(callback) } }
    }.distinctUntilChanged()

    /** Some devices refuse these calls by mistake; the app then works without watching the network. */
    private inline fun guarded(block: () -> Unit): Boolean = try {
        block()
        true
    } catch (exception: SecurityException) {
        Timber.w(exception, "The network cannot be watched")
        false
    } catch (exception: IllegalArgumentException) {
        Timber.w(exception, "The network cannot be watched")
        false
    }

    private fun NetworkCapabilities.hasCheckedInternet() =
        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
