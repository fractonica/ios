package org.fractonica.instruments

import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emptyFlow

internal object Networks {
    /** Tells now, and each time the phone is on another network, or on one again. Nothing where there is no Android. */
    fun arrivals(): Flow<Unit> {
        val manager = ThisDevice.context?.getSystemService(ConnectivityManager::class.java) ?: return emptyFlow()
        return callbackFlow {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    trySend(Unit)
                }
            }
            manager.registerDefaultNetworkCallback(callback)
            awaitClose { manager.unregisterNetworkCallback(callback) }
        }.conflate()
    }
}
