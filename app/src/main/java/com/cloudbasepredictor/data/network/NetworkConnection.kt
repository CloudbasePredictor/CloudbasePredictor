package com.cloudbasepredictor.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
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

/**
 * Watches the default network of the app; only one that Android has checked for internet access counts. Android takes
 * a VPN for checked even while no network carries it, so a VPN counts only together with a network below it. That one
 * need not be checked: where Android's own check is blocked, the VPN can still work.
 */
class AndroidNetworkConnection @Inject constructor(private val context: Context) : NetworkConnection {
    override fun isOnline(): Flow<Boolean> = callbackFlow {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val watch = NetworkWatch { trySend(it) }
        val isWatchingBelow = guarded {
            // The first one registered is told first, so the default network finds the networks below a VPN known.
            connectivity.registerNetworkCallback(NETWORK_BELOW_VPN, watch.belowVpn)
        }
        val isWatchingDefault = isWatchingBelow && guarded {
            // Without any network the callback says nothing at first.
            val active = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            if (active?.hasCheckedInternet() != true) trySend(false)
            connectivity.registerDefaultNetworkCallback(watch.default)
        }
        awaitClose {
            if (isWatchingDefault) guarded { connectivity.unregisterNetworkCallback(watch.default) }
            if (isWatchingBelow) guarded { connectivity.unregisterNetworkCallback(watch.belowVpn) }
        }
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

    internal companion object {
        /** A request leaves VPNs out by itself. */
        val NETWORK_BELOW_VPN: NetworkRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
    }
}

/** Puts together what the two callbacks tell; Android calls both on one thread. */
internal class NetworkWatch(private val onChange: (isOnline: Boolean) -> Unit) {
    private val networksBelowVpn = mutableSetOf<Network>()

    /** Null without a default network and until Android has told of it. */
    private var defaultCapabilities: NetworkCapabilities? = null
    private var isBlocked = false

    val belowVpn = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            networksBelowVpn += network
            report()
        }

        override fun onLost(network: Network) {
            networksBelowVpn -= network
            report()
        }
    }

    val default = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            defaultCapabilities = networkCapabilities
            report()
        }

        /** Android can keep an app off a working network, for example to save the battery. */
        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
            isBlocked = blocked
            report()
        }

        /** Not called when another network takes over at once. */
        override fun onLost(network: Network) {
            defaultCapabilities = null
            onChange(false)
        }
    }

    private fun report() {
        val capabilities = defaultCapabilities ?: return
        val isCarried = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) ||
            networksBelowVpn.isNotEmpty()
        onChange(capabilities.hasCheckedInternet() && isCarried && !isBlocked)
    }
}

private fun NetworkCapabilities.hasCheckedInternet() =
    hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
