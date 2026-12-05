/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.voicechannels

import androidx.compose.runtime.Immutable
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelParticipant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf

/**
 * Lattice: the voice channels of the room list, as on the desktop.
 *
 * @property isEnabled whether call rooms are shown as voice channels (Labs).
 * @property showSections whether the list is split into Text channels and Voice channels: inside a space that has both.
 * @property connectedRoomId the room whose call the user is in, if any.
 * @property participants who is in each voice channel's call, by room; a channel nobody is in has no entry.
 */
@Immutable
data class VoiceChannelsState(
    val isEnabled: Boolean,
    val showSections: Boolean,
    val connectedRoomId: RoomId?,
    val participants: ImmutableMap<RoomId, ImmutableList<VoiceChannelParticipant>>,
) {
    fun participantsOf(roomId: RoomId): ImmutableList<VoiceChannelParticipant> = participants[roomId] ?: persistentListOf()

    companion object {
        val Disabled = VoiceChannelsState(
            isEnabled = false,
            showSections = false,
            connectedRoomId = null,
            participants = persistentMapOf(),
        )
    }
}
