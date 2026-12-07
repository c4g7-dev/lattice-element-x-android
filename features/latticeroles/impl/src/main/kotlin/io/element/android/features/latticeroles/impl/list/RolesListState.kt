/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.list

import androidx.compose.runtime.Immutable
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.api.roles.LatticeRole
import kotlinx.collections.immutable.ImmutableList

/**
 * The Roles settings of a space, or of a room that belongs to no space.
 *
 * @property roles its own roles in rank order, the highest first, as the user's last change will leave them.
 * @property canEdit whether the power levels let the user send `io.lattice.roles`: create, edit, reorder and delete.
 * @property saveFailed whether the last change could not be sent.
 * @property eventSink where the screen sends what the user does.
 */
data class RolesListState(
    val roles: AsyncData<ImmutableList<RoleRow>>,
    val canEdit: Boolean,
    val saveFailed: Boolean,
    val eventSink: (RolesListEvent) -> Unit,
)

/** A row of the list: a role, and how many members of the room have it. */
@Immutable
data class RoleRow(
    val role: LatticeRole,
    val memberCount: Int,
)
