/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.voicechannels

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.call.api.CallLiveState
import io.element.android.features.call.api.CallLiveStateProvider
import io.element.android.features.call.api.CurrentCall
import io.element.android.features.call.api.CurrentCallService
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelParticipant
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelsSource
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelsState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import java.util.concurrent.ConcurrentHashMap

/**
 * Lattice: who is in each voice channel of the room list, as on the desktop: the members of each call room's call, with
 * their name and avatar in that room, and while the user is in the call, who speaks, who is muted, who shares their
 * screen and whether the user is deafened. The live part comes from the native call: with the WebView call, only who
 * is there is known. The space's screen lists its voice channels from it too, as [VoiceChannelsSource].
 */
@SingleIn(SessionScope::class)
@Inject
class VoiceChannelsDataSource(
    private val client: MatrixClient,
    private val featureFlagService: FeatureFlagService,
    private val callLiveStateProvider: CallLiveStateProvider,
    private val currentCallService: CurrentCallService,
) : VoiceChannelsSource {
    private data class Profile(val name: String, val avatarUrl: String?)

    /** Names and avatars by room, as a member's can differ from room to room. Read once: a call is short. */
    private val profiles = ConcurrentHashMap<Pair<RoomId, UserId>, Profile>()

    /**
     * The voice channels' state, for the rooms of [summaries]. [VoiceChannelsState.showSections] is always false here:
     * the room list knows when it shows a space.
     */
    fun stateFlow(summaries: Flow<List<RoomListRoomSummary>>): Flow<VoiceChannelsState> =
        voiceChannelsFlow(summaries.map { rooms -> rooms.filter { it.isVoiceChannel }.associate { it.roomId to it.callParticipantIds } })

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun voiceChannelsFlow(channels: Flow<Map<RoomId, List<UserId>>>): Flow<VoiceChannelsState> =
        featureFlagService.isFeatureEnabledFlow(FeatureFlags.VoiceChannels)
            .distinctUntilChanged()
            .flatMapLatest { isEnabled ->
                if (!isEnabled) {
                    flowOf(VoiceChannelsState.Disabled)
                } else {
                    combine(
                        channels.distinctUntilChanged(),
                        callLiveStateProvider.liveState(client.sessionId),
                        currentCallService.currentCall,
                    ) { channels, liveState, currentCall ->
                        Triple(channels, liveState, currentCall)
                    }
                        .mapLatest { (channels, liveState, currentCall) ->
                            buildState(channels, liveState, currentCall)
                        }
                }
            }
            .distinctUntilChanged()

    private suspend fun buildState(
        channels: Map<RoomId, List<UserId>>,
        liveState: CallLiveState?,
        currentCall: CurrentCall,
    ): VoiceChannelsState {
        val connectedRoomId = liveState?.roomId ?: (currentCall as? CurrentCall.RoomCall)?.roomId
        val participants = channels.mapNotNull { (roomId, memberIds) ->
            val live = liveState?.takeIf { it.roomId == roomId }
            // The call knows of a newcomer before the room's state says so, and the other way round when leaving.
            val userIds = (memberIds + live?.participants?.keys.orEmpty()).distinct()
            if (userIds.isEmpty()) return@mapNotNull null
            roomId to participantsOf(roomId, userIds, live)
        }.toMap().toImmutableMap()
        return VoiceChannelsState(
            isEnabled = true,
            showSections = false,
            connectedRoomId = connectedRoomId,
            participants = participants,
        )
    }

    private suspend fun participantsOf(roomId: RoomId, userIds: List<UserId>, live: CallLiveState?): ImmutableList<VoiceChannelParticipant> {
        val missing = userIds.filterNot { profiles.containsKey(roomId to it) }
        if (missing.isNotEmpty()) {
            client.getRoom(roomId)?.use { room ->
                missing.forEach { userId ->
                    val name = room.userDisplayName(userId).getOrNull()?.takeIf { it.isNotBlank() }
                    val avatarUrl = room.userAvatarUrl(userId).getOrNull()
                    // A member whose name is not known yet is asked for again next time.
                    if (name != null) profiles[roomId to userId] = Profile(name, avatarUrl)
                }
            }
        }
        return userIds.map { userId ->
            val profile = profiles[roomId to userId]
            val liveParticipant = live?.participants?.get(userId)
            VoiceChannelParticipant(
                userId = userId,
                name = profile?.name ?: userId.extractedDisplayName,
                avatarUrl = profile?.avatarUrl,
                isSpeaking = liveParticipant?.isSpeaking == true,
                isMuted = liveParticipant?.isMuted == true,
                isDeafened = live?.isDeafened == true && userId == client.sessionId,
                isSharingScreen = liveParticipant?.isSharingScreen == true,
            )
        }.toImmutableList()
    }
}
