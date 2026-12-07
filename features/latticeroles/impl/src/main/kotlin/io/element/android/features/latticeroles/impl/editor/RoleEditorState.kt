/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.editor

import androidx.compose.runtime.Immutable
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.matrix.api.user.MatrixUser
import kotlinx.collections.immutable.ImmutableList

/**
 * The editor of one role, or of a new one, as on the desktop.
 *
 * @property roleId the role's id; null for a new role until it is saved, after which the editor stays open as that role.
 * @property isLoading whether the role is still being read (only for a role that exists).
 * @property name the name as typed.
 * @property nameError what is wrong with the name, once it was changed or a save was tried; null where it is fine.
 * @property color the chosen colour, `0xRRGGBB`, or null for no colour.
 * @property customHex the custom colour field as typed.
 * @property customHexInvalid whether [customHex] is typed but is not a colour.
 * @property hoist whether the role is displayed separately in the member list.
 * @property palette the colours offered, readable on both themes.
 * @property canSave whether the fields can be saved as they are.
 * @property canEdit whether the power levels let the user send `io.lattice.roles`.
 * @property canAssign whether the power levels let the user send `io.lattice.member_roles`.
 * @property members who has the role, by name, with the changes on their way; empty for a new role.
 * @property saveAction a save or a delete: loading while it is sent, a failure where it could not be.
 * @property deleteConfirmation the question asked before the role is deleted, or null.
 * @property memberChangeFailed whether taking the role from a member failed.
 * @property isDone whether the editor is to close: a role that existed was saved or deleted, or was deleted elsewhere.
 * @property eventSink where the screen sends what the user does.
 */
data class RoleEditorState(
    val roleId: String?,
    val isLoading: Boolean,
    val name: String,
    val nameError: RoleNameError?,
    val color: Int?,
    val customHex: String,
    val customHexInvalid: Boolean,
    val hoist: Boolean,
    val palette: ImmutableList<Int>,
    val canSave: Boolean,
    val canEdit: Boolean,
    val canAssign: Boolean,
    val members: ImmutableList<RoleMemberItem>,
    val saveAction: AsyncAction<Unit>,
    val deleteConfirmation: DeleteConfirmation?,
    val memberChangeFailed: Boolean,
    val isDone: Boolean,
    val eventSink: (RoleEditorEvent) -> Unit,
)

enum class RoleNameError {
    /** Nothing but spaces. */
    Empty,

    /** More than 32 characters once trimmed. */
    TooLong,
}

/** A member who has the role; [isPending] while the role is being taken from them. */
@Immutable
data class RoleMemberItem(
    val user: MatrixUser,
    val isPending: Boolean,
)

/** Deleting the role [name], which [memberCount] members have. */
@Immutable
data class DeleteConfirmation(
    val name: String,
    val memberCount: Int,
)
