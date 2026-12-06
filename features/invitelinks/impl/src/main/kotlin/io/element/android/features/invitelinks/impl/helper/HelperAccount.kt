/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.helper

import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.RoomMembershipState
import io.element.android.libraries.matrix.api.room.StateEventType
import io.element.android.libraries.matrix.api.room.powerlevels.RoomPermissions
import io.element.android.libraries.matrix.api.room.powerlevels.use
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Lattice Server's helper account didn't join the space in time. */
class HelperTimeoutException : Exception("The helper account did not join in time")

/**
 * Lattice: Lattice Server's helper account in a space, as the desktop's `HelperAccount`. The account invites the people
 * who open the space's invite links, so it must be in the space and may invite.
 *
 * @param room the space.
 * @param helper the helper account, `bot_user_id` of the service's info.
 * @param joinTimeout how long [turnOn] waits for the helper to join.
 * @param pollInterval how often [turnOn] looks whether the helper joined.
 */
class HelperAccount(
    private val room: JoinedRoom,
    private val helper: UserId,
    private val joinTimeout: Duration = JOIN_TIMEOUT,
    private val pollInterval: Duration = POLL_INTERVAL,
) {
    /** The helper's membership in the space, as the client knows it; null if it never was a member. */
    suspend fun membership(): RoomMembershipState? = room.getUpdatedMember(helper).getOrNull()?.membership

    /** Whether the helper is in the space and may invite: then links can be made. */
    suspend fun isReady(): Boolean {
        if (membership() != RoomMembershipState.JOIN) return false
        return room.roomPermissions().use(false) { it.canUserInvite(helper) }
    }

    /**
     * Whether the user may turn invite links on: they may invite the helper and, if its power level is too low for
     * inviting, raise it.
     */
    suspend fun canTurnOn(): Boolean {
        if (room.info().currentUserMembership != CurrentUserMembership.JOINED) return false
        if (membership() == RoomMembershipState.BAN) return false
        return room.roomPermissions().use(false) { permissions -> permissions.canOwnUserInvite() && permissions.canGiveInviteLevel() }
    }

    private fun RoomPermissions.canGiveInviteLevel(): Boolean {
        return canUserInvite(helper) || canOwnUserSendState(StateEventType.RoomPowerLevels)
    }

    /**
     * Turns invite links on: raises the helper's power level to the space's `invite` level if it is lower, invites the
     * helper, and waits for it to join.
     *
     * @throws HelperTimeoutException if the helper doesn't join in time.
     */
    suspend fun turnOn() {
        val mayInvite = room.roomPermissions().getOrThrow().use { it.canUserInvite(helper) }
        if (!mayInvite) {
            val inviteLevel = room.powerLevels().getOrThrow().invite
            room.updateUserPowerLevel(helper, inviteLevel).getOrThrow()
        }
        val membership = membership()
        if (membership != RoomMembershipState.JOIN && membership != RoomMembershipState.INVITE) {
            room.inviteUserById(helper).getOrThrow()
        }
        var waited = Duration.ZERO
        while (membership() != RoomMembershipState.JOIN) {
            if (waited >= joinTimeout) throw HelperTimeoutException()
            delay(pollInterval)
            waited += pollInterval
        }
    }

    companion object {
        val JOIN_TIMEOUT = 20.seconds
        val POLL_INTERVAL = 500.milliseconds
    }
}
