/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.di.annotations.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

interface DefaultNetworkObserver {
    /**
     * The network the phone uses by default: an id which changes when it changes, for instance from Wi-Fi to mobile data, or
     * null while there is none.
     */
    fun defaultNetwork(): Flow<String?>
}

@ContributesBinding(AppScope::class)
class AndroidDefaultNetworkObserver(
    @ApplicationContext private val context: Context,
) : DefaultNetworkObserver {
    override fun defaultNetwork(): Flow<String?> = callbackFlow {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        var current: Network? = connectivityManager.activeNetwork
        trySend(current?.toString())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                current = network
                trySend(network.toString())
            }

            override fun onLost(network: Network) {
                // When the phone moves to another network, that one becomes available, and the first one may be reported lost after.
                if (network == current) {
                    current = null
                    trySend(null)
                }
            }
        }
        connectivityManager.registerDefaultNetworkCallback(callback)
        awaitClose { connectivityManager.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()
}
