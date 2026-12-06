/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.api

import io.element.android.libraries.matrix.api.MatrixClient

/**
 * Lattice: a push provider which keeps its own connection to a push server, which the user can choose, instead of relying on
 * another app or on Google.
 */
interface PersistentConnectionPushProvider : PushProvider {
    /** The push server used unless the user chose another one. */
    val defaultServerUrl: String

    /** The push server in use for new subscriptions. */
    fun getServerUrl(): String

    /**
     * Checks that [serverUrl] is a push server this provider can use, then moves the subscription of the session to it.
     *
     * @param matrixClient the session to move.
     * @param serverUrl the address of the server, or null for [defaultServerUrl].
     * @return a failure with [InvalidPushServerException] if the server can't be used.
     */
    suspend fun setServerUrl(matrixClient: MatrixClient, serverUrl: String?): Result<Unit>

    /** Whether Android lets the app run in the background without restrictions, which keeps the connection open. */
    fun isIgnoringBatteryOptimizations(): Boolean

    /**
     * Asks the user to let the app run in the background without restrictions.
     *
     * @return false if the system screen could not be opened.
     */
    fun requestIgnoringBatteryOptimizations(): Boolean

    /** Opens the system settings of the notification shown while the connection is open, where the user can hide it. */
    fun openConnectionNotificationSettings()
}

/**
 * The push server can't be used.
 *
 * @property isInvalidUrl true if the address itself is not valid, false if the server could not be reached or is not a push server.
 */
class InvalidPushServerException(val isInvalidUrl: Boolean) : Exception(
    if (isInvalidUrl) "Invalid push server address" else "Not a reachable push server"
)
