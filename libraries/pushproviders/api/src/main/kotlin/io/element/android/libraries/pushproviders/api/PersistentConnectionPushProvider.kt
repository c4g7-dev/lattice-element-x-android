/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.api

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.SessionId

/**
 * Lattice: a push provider which keeps its own connection to a push server, which the user can choose, instead of relying on
 * another app or on Google.
 */
interface PersistentConnectionPushProvider : PushProvider {
    /** The push server used when the user chose none and the homeserver advertises none, or one which can't be used. */
    val defaultServerUrl: String

    /** The push server of the session [sessionId], and where it comes from. */
    suspend fun getServer(sessionId: SessionId): PushServer

    /**
     * Checks that [serverUrl] is a push server this provider can use, then moves the subscription of the session to it.
     *
     * @param matrixClient the session to move.
     * @param serverUrl the address of the server, or null to choose none: the homeserver's push server is then used, checked
     * again even if it could not be used before, or else [defaultServerUrl].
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

/**
 * Lattice: the push server of a session.
 *
 * @property url the address of the server.
 * @property source where it comes from.
 */
data class PushServer(
    val url: String,
    val source: PushServerSource,
)

/**
 * Lattice: where the push server of a session comes from, in the order it is chosen.
 */
enum class PushServerSource {
    /** The user picked it in the settings. */
    User,

    /** The session's homeserver advertises it in its client well-known. */
    Homeserver,

    /** The provider's own, as nothing else was chosen or could be used. */
    Default,
}
