/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.list

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.api.roles.LatticeRole
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

class RolesListStatePreviewParam : PreviewParameterProvider<RolesListState> {
    override val values: Sequence<RolesListState>
        get() = sequenceOf(
            aRolesListState(),
            aRolesListState(roles = AsyncData.Success(persistentListOf())),
            aRolesListState(canEdit = false),
            aRolesListState(roles = AsyncData.Loading()),
            aRolesListState(saveFailed = true),
        )
}

/** The roles of a made-up space on example.org, as on the desktop's picture: two shown separately, one without a colour. */
internal fun aRoleRows() = listOf(
    RoleRow(LatticeRole(id = "admin", name = "Admin", color = 0xe5484d, hoist = true), memberCount = 1),
    RoleRow(LatticeRole(id = "mod", name = "Moderator", color = 0x2d9d66, hoist = true), memberCount = 2),
    RoleRow(LatticeRole(id = "reg", name = "Regulars", color = 0x3b8af5, hoist = false), memberCount = 3),
    RoleRow(LatticeRole(id = "owls", name = "Night owls", color = 0x1a1a40, hoist = false), memberCount = 1),
    RoleRow(LatticeRole(id = "bots", name = "Bots", color = null, hoist = false), memberCount = 0),
).toImmutableList()

internal fun aRolesListState(
    roles: AsyncData<kotlinx.collections.immutable.ImmutableList<RoleRow>> = AsyncData.Success(aRoleRows()),
    canEdit: Boolean = true,
    saveFailed: Boolean = false,
) = RolesListState(
    roles = roles,
    canEdit = canEdit,
    saveFailed = saveFailed,
    eventSink = {},
)
