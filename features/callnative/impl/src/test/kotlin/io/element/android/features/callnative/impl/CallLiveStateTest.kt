/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.callnative.impl

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallConnection
import io.element.android.call.api.ElementCallData
import io.element.android.call.api.ElementCallSnapshot
import io.element.android.call.api.rtc.MatrixRtcTileKind
import io.element.android.call.api.rtc.id.RoomId
import io.element.android.call.test.FakeElementCallController
import io.element.android.call.test.aTile
import io.element.android.call.test.aWindowedRoster
import io.element.android.features.call.api.CallParticipantLiveState
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import kotlinx.coroutines.test.runTest
import org.junit.Test
import io.element.android.call.api.rtc.id.UserId as CallUserId

class CallLiveStateTest {
    private val alice = CallUserId("@alice:example.org")
    private val bob = CallUserId("@bob:example.org")
    private val carol = CallUserId("@carol:example.org")
    private val me = CallUserId("@me:example.org")

    @Test
    fun `who speaks, who is muted and who shares, as far as the call knows`() {
        val aliceTile = aTile("alice", userId = alice, isSpeaking = true)
        val bobTile = aTile("bob", userId = bob, isMicrophoneMuted = true)
        val bobShare = aTile("bob", kind = MatrixRtcTileKind.SCREEN_SHARE, userId = bob)
        val carolTile = aTile("carol", userId = carol, isSpeaking = true)
        val snapshot = aSnapshot().copy(
            // Carol's tile is outside the window the call's screen asked records for: in the call, nothing else known.
            roster = aWindowedRoster(aliceTile, bobShare, bobTile, carolTile, detailFor = setOf(aliceTile.id, bobTile.id, bobShare.id)),
            ownTile = aTile("me", userId = me, isSpeaking = true),
            isMicrophoneMuted = true,
            isDeafened = true,
        )

        val state = snapshot.toCallLiveState()

        assertThat(state.roomId).isEqualTo(A_ROOM_ID)
        assertThat(state.isDeafened).isTrue()
        assertThat(state.participants).containsExactlyEntriesIn(
            mapOf(
                UserId(alice.value) to CallParticipantLiveState(isSpeaking = true, isMuted = false, isSharingScreen = false),
                UserId(bob.value) to CallParticipantLiveState(isSpeaking = false, isMuted = true, isSharingScreen = true),
                UserId(carol.value) to CallParticipantLiveState(isSpeaking = false, isMuted = null, isSharingScreen = false),
                // Muted, the user's own voice does not count as speaking.
                UserId(me.value) to CallParticipantLiveState(isSpeaking = false, isMuted = true, isSharingScreen = false),
            )
        )
    }

    @Test
    fun `someone sharing only a second or third screen shares`() {
        val aliceTile = aTile("alice", userId = alice)
        val aliceSecond = aTile("alice", kind = MatrixRtcTileKind.SCREEN_SHARE_2, userId = alice)
        val bobTile = aTile("bob", userId = bob)
        val bobThird = aTile("bob", kind = MatrixRtcTileKind.SCREEN_SHARE_3, userId = bob)
        val carolTile = aTile("carol", userId = carol)
        val snapshot = aSnapshot().copy(
            roster = aWindowedRoster(aliceSecond, bobThird, aliceTile, bobTile, carolTile, detailFor = setOf(aliceTile.id, bobTile.id, carolTile.id)),
        )

        val sharing = snapshot.toCallLiveState().participants.mapValues { it.value.isSharingScreen }

        assertThat(sharing).containsExactly(UserId(alice.value), true, UserId(bob.value), true, UserId(carol.value), false)
    }

    @Test
    fun `the session's call state follows its controller, nothing without a call`() = runTest {
        val controller = FakeElementCallController()
        val provider = DefaultCallLiveStateProvider(FakeElementCallControllers(controller))
        provider.liveState(A_SESSION_ID).test {
            assertThat(awaitItem()).isNull()
            controller.state.value = aSnapshot()
            assertThat(awaitItem()?.roomId).isEqualTo(A_ROOM_ID)
            controller.state.value = null
            assertThat(awaitItem()).isNull()
        }
    }

    private fun aSnapshot() = ElementCallSnapshot(
        callData = ElementCallData(roomId = RoomId(A_ROOM_ID.value), isAudioCall = true, isStartingCall = false),
        connection = ElementCallConnection.RequestingPermission,
    )
}
