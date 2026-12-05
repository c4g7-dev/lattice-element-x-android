/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.voicechannels

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.features.call.api.CallLiveState
import io.element.android.features.call.api.CallParticipantLiveState
import io.element.android.features.call.api.CurrentCall
import io.element.android.features.call.test.FakeCallLiveStateProvider
import io.element.android.features.call.test.FakeCurrentCallService
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.A_USER_ID_3
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelParticipant
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class VoiceChannelsDataSourceTest {
    private val names = mapOf(
        A_SESSION_ID to "Alice",
        A_USER_ID_2 to "Bob",
    )
    private val room = FakeBaseRoom(
        roomId = A_ROOM_ID,
        userDisplayNameResult = { userId -> Result.success(names[userId]) },
        userAvatarUrlResult = { Result.success(null) },
    )
    private val client = FakeMatrixClient().apply { givenGetRoomResult(A_ROOM_ID, room) }
    private val liveStateProvider = FakeCallLiveStateProvider()
    private val currentCallService = FakeCurrentCallService()

    private fun aVoiceChannel(participants: List<UserId> = emptyList()) = aRoomListRoomSummary(
        id = A_ROOM_ID.value,
        isVoiceChannel = true,
        callParticipantIds = participants,
    )

    private fun createDataSource(isEnabled: Boolean = true) = VoiceChannelsDataSource(
        client = client,
        featureFlagService = FakeFeatureFlagService(initialState = mapOf(FeatureFlags.VoiceChannels.key to isEnabled)),
        callLiveStateProvider = liveStateProvider,
        currentCallService = currentCallService,
    )

    @Test
    fun `without the voice channels of Labs, nothing`() = runTest {
        createDataSource(isEnabled = false).stateFlow(MutableStateFlow(listOf(aVoiceChannel(listOf(A_USER_ID_2))))).test {
            assertThat(awaitItem()).isEqualTo(VoiceChannelsState.Disabled)
        }
    }

    @Test
    fun `who is in a voice channel, with their name in the room, and only voice channels`() = runTest {
        val summaries = MutableStateFlow<List<RoomListRoomSummary>>(
            listOf(
                aVoiceChannel(listOf(A_USER_ID_2, A_USER_ID_3)),
                // An ordinary room with a call: not a voice channel.
                aRoomListRoomSummary(id = A_ROOM_ID_2.value, callParticipantIds = listOf(A_USER_ID_2)),
            )
        )
        createDataSource().stateFlow(summaries).test {
            val state = awaitItem()
            assertThat(state.isEnabled).isTrue()
            assertThat(state.connectedRoomId).isNull()
            assertThat(state.participants.keys).containsExactly(A_ROOM_ID)
            assertThat(state.participantsOf(A_ROOM_ID)).containsExactly(
                aParticipant(A_USER_ID_2, "Bob"),
                // Without a name in the room, the one in their Matrix ID.
                aParticipant(A_USER_ID_3, "carol"),
            ).inOrder()

            summaries.value = listOf(aVoiceChannel())
            assertThat(awaitItem().participants).isEmpty()
        }
    }

    @Test
    fun `in the call, who speaks, who is muted, who shares, and the user deafened`() = runTest {
        val summaries = MutableStateFlow(listOf(aVoiceChannel(listOf(A_SESSION_ID, A_USER_ID_2))))
        createDataSource().stateFlow(summaries).test {
            assertThat(awaitItem().connectedRoomId).isNull()
            liveStateProvider.state.value = CallLiveState(
                roomId = A_ROOM_ID,
                isDeafened = true,
                participants = mapOf(
                    A_SESSION_ID to CallParticipantLiveState(isSpeaking = false, isMuted = true, isSharingScreen = false),
                    A_USER_ID_2 to CallParticipantLiveState(isSpeaking = true, isMuted = false, isSharingScreen = true),
                    // In the call before the room's state says so.
                    A_USER_ID_3 to CallParticipantLiveState(isSpeaking = false, isMuted = null, isSharingScreen = false),
                ),
            )
            val state = awaitItem()
            assertThat(state.connectedRoomId).isEqualTo(A_ROOM_ID)
            assertThat(state.participantsOf(A_ROOM_ID)).containsExactly(
                aParticipant(A_SESSION_ID, "Alice", isMuted = true, isDeafened = true),
                aParticipant(A_USER_ID_2, "Bob", isSpeaking = true, isSharingScreen = true),
                aParticipant(A_USER_ID_3, "carol"),
            ).inOrder()
        }
    }

    @Test
    fun `a call in the WebView marks its voice channel connected`() = runTest {
        createDataSource().stateFlow(MutableStateFlow(listOf(aVoiceChannel(listOf(A_SESSION_ID))))).test {
            assertThat(awaitItem().connectedRoomId).isNull()
            currentCallService.currentCall.value = CurrentCall.RoomCall(A_ROOM_ID)
            assertThat(awaitItem().connectedRoomId).isEqualTo(A_ROOM_ID)
        }
    }

    private fun aParticipant(
        userId: UserId,
        name: String,
        isSpeaking: Boolean = false,
        isMuted: Boolean = false,
        isDeafened: Boolean = false,
        isSharingScreen: Boolean = false,
    ) = VoiceChannelParticipant(
        userId = userId,
        name = name,
        avatarUrl = null,
        isSpeaking = isSpeaking,
        isMuted = isMuted,
        isDeafened = isDeafened,
        isSharingScreen = isSharingScreen,
    )
}
