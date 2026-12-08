/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.preferences.api.store

/**
 * Lattice: the link previews' settings, the same as the desktop app's.
 *
 * @property showPreviews whether links in messages show a preview card.
 * @property onlySenderPreviewsInEncryptedRooms in an encrypted room, show only the previews the sender's app made and
 *     sent with the message, so that no homeserver learns the links of the chat. Off, the user's homeserver may fetch
 *     them too, and then sees the links.
 * @property sendPreviews whether a message with a link is sent with its preview, made by this app.
 * @property popOutPlayingVideoOnLeave whether a video playing in its card goes on in the mini player when the user
 *     leaves its chat. Off, it pauses there, and goes on from the same moment when played again. A paused video stays
 *     where it is either way.
 */
data class LinkPreviewSettings(
    val showPreviews: Boolean = true,
    val onlySenderPreviewsInEncryptedRooms: Boolean = true,
    val sendPreviews: Boolean = true,
    val popOutPlayingVideoOnLeave: Boolean = false,
)
