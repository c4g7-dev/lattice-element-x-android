/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.roles

import androidx.compose.runtime.Immutable
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * Lattice: the members shown under one role that is shown as a group of its own in the member list, with the header
 * `<role name> — <count>`.
 */
@Immutable
data class LatticeRoleGroup<T>(
    val role: LatticeRole,
    val members: ImmutableList<T>,
)

/** Lattice: [members] sorted into [groups] of the roles shown as groups of their own, and the [rest]. */
@Immutable
data class LatticeRoleGrouping<T>(
    val groups: ImmutableList<LatticeRoleGroup<T>>,
    val rest: ImmutableList<T>,
)

/**
 * Sorts [members] into the groups of the hoisted roles, as the desktop does: the groups in rank order, each member once,
 * under the highest hoisted role they have, in the order they came in; groups nobody is in are left out. Everybody
 * without a hoisted role is in the rest, in their order. Without roles, everybody is.
 */
fun <T> LatticeRoles.groupByHoistedRole(members: List<T>, userIdOf: (T) -> UserId): LatticeRoleGrouping<T> {
    if (isEmpty) return LatticeRoleGrouping(groups = persistentListOf(), rest = members.toImmutableList())
    val byRole = LinkedHashMap<String, MutableList<T>>()
    val rest = mutableListOf<T>()
    members.forEach { member ->
        val role = hoistedRoleOf(userIdOf(member))
        if (role == null) {
            rest += member
        } else {
            byRole.getOrPut(role.id) { mutableListOf() } += member
        }
    }
    val groups = roles
        .mapNotNull { role -> byRole[role.id]?.let { LatticeRoleGroup(role, it.toImmutableList()) } }
        .toImmutableList()
    return LatticeRoleGrouping(groups = groups, rest = rest.toImmutableList())
}
