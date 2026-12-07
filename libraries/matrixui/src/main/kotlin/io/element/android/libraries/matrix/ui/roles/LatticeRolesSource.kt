/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.roles

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import kotlinx.coroutines.flow.Flow

/**
 * Lattice: the Discord-like roles that apply to a room (see [io.element.android.libraries.matrix.api.roles.LatticeRolesResolution]),
 * for the timeline's sender names, the member list and a member's profile.
 */
fun interface LatticeRolesSource {
    /**
     * The roles that apply to [roomId]: what was known when the room was last open, at once, then what the homeserver
     * says, again while the flow is collected. [LatticeRoles.NONE] where none apply.
     */
    fun rolesFlow(roomId: RoomId): Flow<LatticeRoles>

    /**
     * Forgets what is known of the roles held by [roomId], so that every [rolesFlow] being collected reads them again at
     * once: after a change sent from this app, which the sync may bring late or not at all.
     */
    fun invalidate(roomId: RoomId) = Unit
}
