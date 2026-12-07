/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl

import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.room.RoomMember
import io.element.android.libraries.matrix.api.room.RoomMembershipState

/**
 * The users who have the role [roleId], as on the desktop: those whose `io.lattice.member_roles` names it, leaving out
 * those who left the room or were banned from it ([members], by user id; a user it does not know counts).
 */
internal fun LatticeRoles.holdersOf(roleId: String, members: Map<UserId, RoomMember>): Set<UserId> {
    return memberRoleIds.keys
        .filter { userId -> rolesOf(userId).any { it.id == roleId } }
        .filter { userId ->
            val membership = members[userId]?.membership
            membership != RoomMembershipState.LEAVE && membership != RoomMembershipState.BAN
        }
        .toSet()
}
