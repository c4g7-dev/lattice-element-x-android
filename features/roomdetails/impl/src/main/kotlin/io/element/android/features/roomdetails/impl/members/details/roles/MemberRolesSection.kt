/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.members.details.roles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.userprofile.shared.UserProfileView
import io.element.android.features.userprofile.shared.aUserProfileState
import io.element.android.libraries.designsystem.components.dialogs.ErrorDialog
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ListSectionHeader
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.ui.roles.aLatticeRolesPreview
import io.element.android.libraries.matrix.ui.roles.rememberReadableRoleColor
import io.element.android.libraries.matrix.ui.R as MatrixUiR

/**
 * Lattice: the Roles section of a member's profile, as in the desktop's member info: a checkbox per role, each with a dot
 * and its name in the role's colour. Nothing is drawn for users who may not give roles, nor where no roles apply.
 */
@Composable
fun MemberRolesSection(
    state: MemberRolesState,
    modifier: Modifier = Modifier,
) {
    if (!state.canAssign || state.options.isEmpty()) return
    Column(modifier = modifier) {
        ListSectionHeader(title = stringResource(MatrixUiR.string.lattice_roles_title), hasDivider = true)
        state.options.forEach { option ->
            ListItem(
                // Dimmed while the homeserver does not have the change yet
                leadingContent = ListItemContent.Checkbox(checked = option.isAssigned, enabled = !option.isPending),
                content = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(rememberReadableRoleColor(option.role.color) ?: ElementTheme.colors.iconTertiary, CircleShape)
                        )
                        Text(
                            text = option.role.name,
                            color = rememberReadableRoleColor(option.role.color) ?: ElementTheme.colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                onClick = { state.eventSink(MemberRolesEvent.SetRole(option.role.id, !option.isAssigned)) },
            )
        }
    }
    if (state.failed) {
        ErrorDialog(
            content = stringResource(MatrixUiR.string.lattice_roles_assign_failed),
            onSubmit = { state.eventSink(MemberRolesEvent.DismissError) },
        )
    }
}

@PreviewsDayNight
@Composable
internal fun MemberRolesSectionPreview(@PreviewParameter(MemberRolesStatePreviewParam::class) state: MemberRolesState) = ElementPreview {
    val bruno = UserId("@bruno:example.org")
    UserProfileView(
        state = aUserProfileState(userId = bruno, userName = "Bruno", latticeRoles = aLatticeRolesPreview().rolesOf(bruno)),
        onShareUser = {},
        onOpenDm = {},
        onStartCall = { _, _ -> },
        goBack = {},
        openAvatarPreview = { _, _ -> },
        onVerifyClick = {},
        latticeRolesSection = { MemberRolesSection(state) },
    )
}
