/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.room

sealed interface RoomType {
    data object Space : RoomType
    data object Room : RoomType
    data class Other(val type: String) : RoomType

    companion object {
        /** Lattice: the type of a room that is its call (MSC3417), what Lattice shows as a voice channel. */
        const val CALL = "org.matrix.msc3417.call"

        /** Lattice: Element's older video rooms, which are their call as well. */
        const val ELEMENT_VIDEO = "io.element.video"

        /** The type of a room from the `type` of its `m.room.create` content: null or absent is an ordinary room. */
        fun fromCreateType(type: String?): RoomType = when (type) {
            null -> Room
            "m.space" -> Space
            else -> Other(type)
        }
    }
}

/**
 * Lattice: whether the room is a voice channel, a room that is its call, as on the desktop: a call room
 * (`org.matrix.msc3417.call`) or one of Element's video rooms.
 */
val RoomType.isVoiceChannel: Boolean
    get() = this is RoomType.Other && (type == RoomType.CALL || type == RoomType.ELEMENT_VIDEO)
