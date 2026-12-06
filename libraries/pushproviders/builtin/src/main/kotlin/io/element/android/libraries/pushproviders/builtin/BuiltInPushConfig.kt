/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

/**
 * Lattice: the built-in push connection, which needs no distributor app and no Google. The app subscribes itself to a topic of an
 * ntfy server, which is also the Matrix push gateway the homeserver posts to (`/_matrix/push/v1/notify`).
 */
object BuiltInPushConfig {
    /** The name of the provider, which is stored for each session: never change it. */
    const val NAME = "Lattice"

    /** After Firebase (0) and UnifiedPush (1), so that an installed distributor app is still chosen first, as upstream does. */
    const val INDEX = 2

    /** The value of the provider's only distributor, stored for each session: never change it. */
    const val DISTRIBUTOR_VALUE = "io.lattice.builtin"

    /** The ntfy server used when the user chose none and the homeserver advertises none, or one which can't be used. */
    const val DEFAULT_SERVER_URL = "https://ntfy.sh"
}
