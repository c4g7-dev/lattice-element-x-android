/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.roles

import androidx.compose.runtime.Immutable
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList

/**
 * Lattice: one of the Discord-like roles of a space, or of a room in no space (`io.lattice.roles`): a name, a colour and
 * whether its members are shown as a group of their own. A role is cosmetic: it grants nothing, power levels still do.
 *
 * @property id the role's id, `[a-z0-9_-]{1,32}`, unique within its event and never changed.
 * @property name the role's name, 1 to 32 characters, trimmed.
 * @property color the role's colour as `0xRRGGBB`, as the event has it, or null for a role without a colour.
 * @property hoist whether the member list shows the role's members as a group of their own.
 */
@Immutable
data class LatticeRole(
    val id: String,
    val name: String,
    val color: Int?,
    val hoist: Boolean,
)

/**
 * Lattice: the roles that apply to a room, and who has which, as read from the room the roles were found in
 * ([sourceRoomId]): the room itself, or its space. [NONE] where no roles apply: everything then looks as upstream.
 *
 * @property roles the valid roles, highest first: the order of the event's array is the rank.
 * @property memberRoleIds the role ids of each member's `io.lattice.member_roles` event, as the event lists them; ids of
 * no role, and repeated ids, are ignored when they are read.
 * @property sourceRoomId the room or space the roles and the assignments were read from, null for [NONE].
 */
@Immutable
data class LatticeRoles(
    val roles: ImmutableList<LatticeRole>,
    val memberRoleIds: ImmutableMap<UserId, ImmutableList<String>>,
    val sourceRoomId: RoomId?,
) {
    private val rankById: Map<String, Int> = roles.withIndex().associate { (index, role) -> role.id to index }

    private val rolesByMember: Map<UserId, ImmutableList<LatticeRole>> by lazy {
        memberRoleIds.mapValues { (_, ids) ->
            ids.mapNotNull(rankById::get).distinct().sorted().map(roles::get).toImmutableList()
        }
    }

    /** Whether there are no roles: then nothing is coloured, grouped or listed. */
    val isEmpty: Boolean get() = roles.isEmpty()

    /** The roles of [userId], highest first, without unknown or repeated ids; empty for a member without roles. */
    fun rolesOf(userId: UserId): ImmutableList<LatticeRole> = rolesByMember[userId] ?: persistentListOf()

    /** The colour of [userId], `0xRRGGBB`: that of their highest role with a colour, or null where none has one. */
    fun colorOf(userId: UserId): Int? = rolesOf(userId).firstNotNullOfOrNull { it.color }

    /** The highest of [userId]'s roles that is shown as a group of its own in the member list, or null. */
    fun hoistedRoleOf(userId: UserId): LatticeRole? = rolesOf(userId).firstOrNull { it.hoist }

    companion object {
        /** No roles apply: Element's colour per user id, the member list's own sections, no chips. */
        val NONE = LatticeRoles(roles = persistentListOf(), memberRoleIds = persistentMapOf(), sourceRoomId = null)
    }
}
