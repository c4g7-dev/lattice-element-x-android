/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.editor

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.features.latticeroles.impl.RolePalette
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.MatrixUser
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

class RoleEditorStatePreviewParam : PreviewParameterProvider<RoleEditorState> {
    override val values: Sequence<RoleEditorState>
        get() = sequenceOf(
            aRoleEditorState(),
            aRoleEditorState(roleId = null, name = "", color = null, customHex = "", hoist = false, members = persistentListOf()),
            aRoleEditorState(
                roleId = null,
                name = "  ",
                nameError = RoleNameError.Empty,
                color = 0x6875f5,
                customHex = "#6875f",
                customHexInvalid = true,
                members = persistentListOf(),
            ),
            aRoleEditorState(
                name = "Night owls",
                color = 0x1a1a40,
                customHex = "#1a1a40",
                hoist = false,
                members = persistentListOf(RoleMemberItem(MatrixUser(UserId("@elif:example.org"), "Elif"), isPending = true)),
            ),
            aRoleEditorState(deleteConfirmation = DeleteConfirmation(name = "Moderator", memberCount = 2)),
            aRoleEditorState(canEdit = false, canAssign = false),
        )
}

/** Moderator of a made-up space on example.org, held by Ada and Ben. */
internal fun aRoleEditorState(
    roleId: String? = "mod",
    name: String = "Moderator",
    nameError: RoleNameError? = null,
    color: Int? = 0x2d9d66,
    customHex: String = "#2d9d66",
    customHexInvalid: Boolean = false,
    hoist: Boolean = true,
    canEdit: Boolean = true,
    canAssign: Boolean = true,
    members: ImmutableList<RoleMemberItem> = persistentListOf(
        RoleMemberItem(MatrixUser(UserId("@ada:example.org"), "Ada"), isPending = false),
        RoleMemberItem(MatrixUser(UserId("@ben:example.org"), "Ben"), isPending = false),
    ),
    deleteConfirmation: DeleteConfirmation? = null,
) = RoleEditorState(
    roleId = roleId,
    isLoading = false,
    name = name,
    nameError = nameError,
    color = color,
    customHex = customHex,
    customHexInvalid = customHexInvalid,
    hoist = hoist,
    palette = RolePalette.colors,
    canSave = canEdit && nameError == null && !customHexInvalid,
    canEdit = canEdit,
    canAssign = canAssign,
    members = members,
    saveAction = AsyncAction.Uninitialized,
    deleteConfirmation = deleteConfirmation,
    memberChangeFailed = false,
    isDone = false,
    eventSink = {},
)
