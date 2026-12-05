/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.roomlist

import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.room.RoomType
import io.element.android.libraries.matrix.api.room.isVoiceChannel

data class RoomSummary(
    val info: RoomInfo,
    val latestEvent: LatestEventValue,
    /** Lattice: what the room is, from its creation event; an ordinary room while that is not known yet. */
    val roomType: RoomType = RoomType.Room,
) {
    val roomId = info.id
    val latestEventTimestamp = when (latestEvent) {
        is LatestEventValue.None -> null
        is LatestEventValue.Local -> latestEvent.timestamp
        is LatestEventValue.Remote -> latestEvent.timestamp
        is LatestEventValue.RoomInvite -> latestEvent.timestamp
    }
    val isDm = info.isDm

    /** Lattice: a room that is its call, shown as a voice channel. */
    val isVoiceChannel = roomType.isVoiceChannel
}
