/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.roles

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRole
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesPermissions
import kotlinx.coroutines.flow.Flow

/**
 * Lattice: changes the Discord-like roles of a room that holds them (a space, or a room in no space), as the desktop does:
 * every change reads the event as the homeserver has it at that moment and sends it back changed, keeping what this app
 * does not know (see [io.element.android.libraries.matrix.api.roles.LatticeRolesWriter]). After a change the roles are read
 * again everywhere they are shown ([LatticeRolesSource.invalidate]).
 */
interface LatticeRolesEditor {
    /**
     * [roomId]'s own roles and who has which, not those of a parent, as for editing them: read from the homeserver at once,
     * again after every change sent from here, when the sync brings one, and every few minutes. A failure where it could not
     * be read; it is tried again a little later.
     */
    fun ownRolesFlow(roomId: RoomId): Flow<Result<LatticeRoles>>

    /** What the power levels of [roomId] let the user do with its roles: at once, then whenever they change. */
    fun permissionsFlow(roomId: RoomId): Flow<LatticeRolesPermissions>

    /**
     * Whether [roomId]'s settings offer Roles, where the desktop offers its Roles tab: a space, or a room that belongs to no
     * space. A room in a space takes its roles from the space, so it offers none. Who may edit them is for [permissionsFlow].
     */
    suspend fun offersRolesSettings(roomId: RoomId): Boolean

    /** Changes the roles of [roomId]: [change] is applied to the roles the homeserver has now, and the result sent. */
    suspend fun changeRoles(roomId: RoomId, change: (List<LatticeRole>) -> List<LatticeRole>): Result<Unit>

    /** Gives [userId] the role [roleId] ([assigned]) or takes it away, in [roomId], the room that holds the roles. */
    suspend fun setMemberRole(roomId: RoomId, userId: UserId, roleId: String, assigned: Boolean): Result<Unit>
}
