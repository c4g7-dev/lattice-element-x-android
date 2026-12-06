/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.helper

import com.google.common.truth.Truth.assertThat
import io.element.android.features.invitelinks.impl.service.failureOf
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomMembershipState
import io.element.android.libraries.matrix.api.room.StateEventType
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.room.defaultRoomPowerLevelValues
import io.element.android.libraries.matrix.test.room.powerlevels.FakeRoomPermissions
import kotlinx.coroutines.test.runTest
import org.junit.Test

class HelperAccountTest {
    @Test
    fun `the helper is ready when it is in the space and may invite`() = runTest {
        assertThat(aHelperAccount(membership = RoomMembershipState.JOIN, helperMayInvite = true).isReady()).isTrue()
        assertThat(aHelperAccount(membership = RoomMembershipState.JOIN, helperMayInvite = false).isReady()).isFalse()
        assertThat(aHelperAccount(membership = RoomMembershipState.INVITE, helperMayInvite = true).isReady()).isFalse()
        assertThat(aHelperAccount(membership = null, helperMayInvite = true).isReady()).isFalse()
    }

    @Test
    fun `links can be turned on by who may invite, and raise the helper's level if needed`() = runTest {
        assertThat(aHelperAccount(iMayInvite = true, helperMayInvite = true).canTurnOn()).isTrue()
        assertThat(aHelperAccount(iMayInvite = true, helperMayInvite = false, iMaySetLevels = true).canTurnOn()).isTrue()
        assertThat(aHelperAccount(iMayInvite = true, helperMayInvite = false, iMaySetLevels = false).canTurnOn()).isFalse()
        assertThat(aHelperAccount(iMayInvite = false, helperMayInvite = true).canTurnOn()).isFalse()
        assertThat(aHelperAccount(iMayInvite = true, helperMayInvite = true, membership = RoomMembershipState.BAN).canTurnOn()).isFalse()
        assertThat(aHelperAccount(iMayInvite = true, helperMayInvite = true, myMembership = CurrentUserMembership.INVITED).canTurnOn()).isFalse()
    }

    @Test
    fun `turning on raises the level to the invite level, invites, and waits for the join`() = runTest {
        var membership: RoomMembershipState? = null
        var level = 0L
        val levels = mutableListOf<Pair<UserId, Long>>()
        val invites = mutableListOf<UserId>()
        var reads = 0
        val room = FakeJoinedRoom(
            baseRoom = FakeBaseRoom(
                roomPermissions = FakeRoomPermissions(canUserInvite = { level >= 20L }),
                powerLevelsResult = { Result.success(defaultRoomPowerLevelValues().copy(invite = 20L)) },
                getUpdatedMemberResult = { userId ->
                    reads++
                    // The helper joins a second after the invite.
                    if (membership == RoomMembershipState.INVITE && reads > 3) membership = RoomMembershipState.JOIN
                    membership?.let { Result.success(aRoomMember(userId = userId, membership = it)) } ?: Result.failure(IllegalStateException("No member"))
                },
            ),
            updateUserPowerLevelResult = { userId, powerLevel ->
                levels += userId to powerLevel
                level = powerLevel
                Result.success(Unit)
            },
            inviteUserResult = { userId ->
                invites += userId
                membership = RoomMembershipState.INVITE
                Result.success(Unit)
            },
        )
        HelperAccount(room, HELPER).turnOn()
        assertThat(levels).containsExactly(HELPER to 20L)
        assertThat(invites).containsExactly(HELPER)
        assertThat(membership).isEqualTo(RoomMembershipState.JOIN)
    }

    @Test
    fun `an invited helper that may invite already is only waited for, and times out after 20 seconds`() = runTest {
        val room = FakeJoinedRoom(
            baseRoom = FakeBaseRoom(
                roomPermissions = FakeRoomPermissions(canUserInvite = { true }),
                getUpdatedMemberResult = { userId -> Result.success(aRoomMember(userId = userId, membership = RoomMembershipState.INVITE)) },
            ),
        )
        val start = testScheduler.currentTime
        val error = failureOf { HelperAccount(room, HELPER).turnOn() }
        assertThat(error).isInstanceOf(HelperTimeoutException::class.java)
        assertThat(testScheduler.currentTime - start).isEqualTo(HelperAccount.JOIN_TIMEOUT.inWholeMilliseconds)
    }

    private fun aHelperAccount(
        membership: RoomMembershipState? = null,
        helperMayInvite: Boolean = false,
        iMayInvite: Boolean = false,
        iMaySetLevels: Boolean = false,
        myMembership: CurrentUserMembership = CurrentUserMembership.JOINED,
    ): HelperAccount {
        val room = FakeJoinedRoom(
            baseRoom = FakeBaseRoom(
                initialRoomInfo = aRoomInfo(currentUserMembership = myMembership),
                roomPermissions = FakeRoomPermissions(
                    canInvite = iMayInvite,
                    canSendState = { it == StateEventType.RoomPowerLevels && iMaySetLevels },
                    canUserInvite = { it == HELPER && helperMayInvite },
                ),
                getUpdatedMemberResult = { userId ->
                    membership?.let { Result.success(aRoomMember(userId = userId, membership = it)) } ?: Result.failure(IllegalStateException("No member"))
                },
            ),
        )
        return HelperAccount(room, HELPER)
    }

    private companion object {
        val HELPER = UserId("@lattice-invites:example.org")
    }
}
