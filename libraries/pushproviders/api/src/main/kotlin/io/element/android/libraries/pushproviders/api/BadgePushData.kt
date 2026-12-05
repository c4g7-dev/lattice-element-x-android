/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.api

/**
 * Lattice: a badge push, which the homeserver sends when the unread count of the user changed because they read a chat, maybe on another
 * device. It carries no event.
 *
 * @property unread the number of rooms with unread notifications, plus the pending invites.
 * @property clientSecret data used when the pusher was configured, to be able to determine the session.
 */
data class BadgePushData(
    val unread: Int,
    val clientSecret: String,
)
