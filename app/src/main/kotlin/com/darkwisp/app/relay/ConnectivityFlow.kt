package com.darkwisp.app.relay

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Connectivity status representing the current network state.
 */
sealed class ConnectivityStatus {
    /** Network is available. [networkId] changes when the underlying transport changes. */
    data class Active(
        val networkId: Long,
        val isMobile: Boolean,
        val isWifi: Boolean = false,
        val isValidated: Boolean = false
    ) : ConnectivityStatus()
    /** No network available. */
    data object Off : ConnectivityStatus()
}

/**
 * Wraps Android's ConnectivityManager.NetworkCallback as a Flow.
 *
 * Emits [ConnectivityStatus.Active] when a network becomes available or changes,
 * and [ConnectivityStatus.Off] when all networks are lost.
 *
 * The flow is debounced (100ms) and deduplicated so rapid WiFi↔cellular handoffs
 * don't cause reconnection storms.
 */
@OptIn(FlowPreview::class)
object ConnectivityFlow {
    private const val TAG = "ConnectivityFlow"

    fun isWifiConnected(context: Context): Boolean {
        val manager = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** True only when the active default network is validated Wi-Fi. */
    fun isCellularConnected(context: Context): Boolean {
        val manager = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun observe(context: Context): Flow<ConnectivityStatus> = callbackFlow {
        val connectivityManager =
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val capabilities = connectivityManager.getNetworkCapabilities(network)
                val isMobile = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
                val isWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                val isValidated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
                val status = ConnectivityStatus.Active(network.networkHandle, isMobile, isWifi, isValidated)
                Log.d(TAG, "Network available: handle=${network.networkHandle}, mobile=$isMobile")
                trySend(status)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val isMobile = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                val isWifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                val isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                val status = ConnectivityStatus.Active(network.networkHandle, isMobile, isWifi, isValidated)
                trySend(status)
            }

            override fun onLost(network: Network) {
                // Check if there's still another active network
                val activeNetwork = connectivityManager.activeNetwork
                if (activeNetwork == null) {
                    Log.d(TAG, "All networks lost")
                    trySend(ConnectivityStatus.Off)
                } else {
                    val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork)
                    val isMobile = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
                    val isWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                    val isValidated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
                    Log.d(TAG, "Network lost but fallback available: handle=${activeNetwork.networkHandle}")
                    trySend(ConnectivityStatus.Active(activeNetwork.networkHandle, isMobile, isWifi, isValidated))
                }
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        connectivityManager.registerNetworkCallback(request, callback)
        Log.d(TAG, "Registered network callback")

        // Emit initial state
        val activeNetwork = connectivityManager.activeNetwork
        if (activeNetwork != null) {
            val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork)
            val isMobile = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            val isWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val isValidated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            trySend(ConnectivityStatus.Active(activeNetwork.networkHandle, isMobile, isWifi, isValidated))
        } else {
            trySend(ConnectivityStatus.Off)
        }

        awaitClose {
            connectivityManager.unregisterNetworkCallback(callback)
            Log.d(TAG, "Unregistered network callback")
        }
    }
        .distinctUntilChanged()
        .debounce(100)
}
