/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import io.element.android.libraries.pushproviders.api.PushServer
import io.element.android.libraries.pushproviders.api.PushServerSource

/**
 * Lattice: the push server of a session, in this order: the one the user picked in the settings; the one the session's
 * homeserver advertises, unless it could not be used; ntfy.sh.
 *
 * @param chosenServerUrl the server the user picked, if any.
 * @param advertisedServer what the session's homeserver advertises, if anything.
 */
fun choosePushServer(chosenServerUrl: String?, advertisedServer: AdvertisedPushServer?): PushServer = when {
    chosenServerUrl != null -> PushServer(chosenServerUrl, PushServerSource.User)
    advertisedServer != null && !advertisedServer.isUnusable -> PushServer(advertisedServer.serverUrl, PushServerSource.Homeserver)
    else -> PushServer(BuiltInPushConfig.DEFAULT_SERVER_URL, PushServerSource.Default)
}
