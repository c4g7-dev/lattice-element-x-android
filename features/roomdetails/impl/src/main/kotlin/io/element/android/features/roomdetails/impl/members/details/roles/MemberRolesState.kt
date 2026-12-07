/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.members.details.roles

import androidx.compose.runtime.Immutable
import io.element.android.libraries.matrix.api.roles.LatticeRole
import kotlinx.collections.immutable.ImmutableList

/**
 * Lattice: the Roles section of a member's profile, as in the desktop's member info: a checkbox per role, for users the
 * power levels let send `io.lattice.member_roles` in the room that holds the roles.
 *
 * @property canAssign whether the user may give roles there; nothing is shown otherwise.
 * @property options every role that applies, in rank order, with whether the member has it.
 * @property failed whether the last change could not be sent; the checkbox went back.
 * @property eventSink where the screen sends what the user does.
 */
data class MemberRolesState(
    val canAssign: Boolean,
    val options: ImmutableList<MemberRoleOption>,
    val failed: Boolean,
    val eventSink: (MemberRolesEvent) -> Unit,
)

/** A role to tick: [isAssigned] as the user's last change leaves it, [isPending] until the homeserver has it. */
@Immutable
data class MemberRoleOption(
    val role: LatticeRole,
    val isAssigned: Boolean,
    val isPending: Boolean,
)
