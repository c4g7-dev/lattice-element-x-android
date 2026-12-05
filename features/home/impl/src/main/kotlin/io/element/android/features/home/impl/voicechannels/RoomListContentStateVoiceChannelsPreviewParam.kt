/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.voicechannels

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.features.home.impl.roomlist.RoomListContentState
import io.element.android.features.home.impl.roomlist.aRoomsContentState
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelParticipant
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelsState
import io.element.android.libraries.matrix.ui.components.channels.aVoiceChannelParticipant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap

/**
 * Lattice: a space's room list with voice channels, made up: nobody in them, people in them, and the user in one,
 * with who speaks, who is muted and who shares their screen.
 */
open class RoomListContentStateVoiceChannelsPreviewParam : PreviewParameterProvider<RoomListContentState> {
    override val values: Sequence<RoomListContentState>
        get() = sequenceOf(
            aVoiceChannelsContentState(),
            aVoiceChannelsContentState(
                participants = persistentMapOf(
                    LOUNGE to persistentListOf(
                        aVoiceChannelParticipant("@alice:example.org", "Alice"),
                        aVoiceChannelParticipant("@bob:example.org", "Bob"),
                    ),
                    GAMES to persistentListOf(
                        aVoiceChannelParticipant("@dana:example.org", "Dana"),
                    ),
                ),
            ),
            aVoiceChannelsContentState(
                connectedRoomId = LOUNGE,
                participants = persistentMapOf(
                    LOUNGE to persistentListOf(
                        aVoiceChannelParticipant("@alice:example.org", "Alice", isSpeaking = true),
                        aVoiceChannelParticipant("@bob:example.org", "Bob", isMuted = true, isSharingScreen = true),
                        aVoiceChannelParticipant("@charlie:example.org", "Charlie", isMuted = true, isDeafened = true),
                    ),
                    GAMES to persistentListOf(
                        aVoiceChannelParticipant("@dana:example.org", "Dana"),
                    ),
                ),
            ),
        )
}

private val LOUNGE = RoomId("!lounge:example.org")
private val GAMES = RoomId("!games:example.org")

private fun aVoiceChannelsContentState(
    connectedRoomId: RoomId? = null,
    participants: Map<RoomId, ImmutableList<VoiceChannelParticipant>> = persistentMapOf(),
) = aRoomsContentState(
    summaries = persistentListOf(
        aRoomListRoomSummary(
            id = "!general:example.org",
            name = "general",
            numberOfUnreadMessages = 3,
            timestamp = "14:18",
            latestEvent = LatestEvent.Synced("Alice: Who is up for a game tonight?"),
        ),
        aRoomListRoomSummary(
            id = GAMES.value,
            name = "Games",
            isVoiceChannel = true,
            latestEvent = LatestEvent.None,
            callParticipantIds = participants[GAMES].orEmpty().map { it.userId },
        ),
        aRoomListRoomSummary(
            id = "!announcements:example.org",
            name = "announcements",
            timestamp = "Yesterday",
            latestEvent = LatestEvent.Synced("Bob: The server moves on Saturday."),
        ),
        aRoomListRoomSummary(
            id = LOUNGE.value,
            name = "Lounge",
            isVoiceChannel = true,
            latestEvent = LatestEvent.None,
            callParticipantIds = participants[LOUNGE].orEmpty().map { it.userId },
        ),
        aRoomListRoomSummary(
            id = "!music:example.org",
            name = "Music",
            isVoiceChannel = true,
            latestEvent = LatestEvent.None,
        ),
    ),
    voiceChannels = VoiceChannelsState(
        isEnabled = true,
        showSections = true,
        connectedRoomId = connectedRoomId,
        participants = participants.toImmutableMap(),
    ),
)
