/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.roles

import io.element.android.libraries.matrix.api.room.StateEventType
import io.element.android.libraries.matrix.api.room.powerlevels.RoomPermissions

/**
 * Lattice: what the user may do with the roles of a room (the space, or the room in no space, that holds them). Both events
 * are ordinary state events, so the room's power levels decide: an entry of their own under `events`, otherwise
 * `state_default`. The homeserver enforces it anyway; this only decides what is shown.
 *
 * @property canEditRoles may send `io.lattice.roles`: create, edit, reorder and delete roles.
 * @property canAssignRoles may send `io.lattice.member_roles`: give roles to members and take them away.
 */
data class LatticeRolesPermissions(
    val canEditRoles: Boolean,
    val canAssignRoles: Boolean,
) {
    companion object {
        /** Neither, as long as the power levels are not known. */
        val NONE = LatticeRolesPermissions(canEditRoles = false, canAssignRoles = false)
    }
}

/** What the power levels let the user do with the roles of the room. */
fun RoomPermissions.latticeRolesPermissions(): LatticeRolesPermissions = LatticeRolesPermissions(
    canEditRoles = canOwnUserSendState(StateEventType.Custom(LatticeRolesParser.ROLES_EVENT_TYPE)),
    canAssignRoles = canOwnUserSendState(StateEventType.Custom(LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE)),
)
