/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.latticeroles.impl.R
import io.element.android.features.latticeroles.impl.RoleDot
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.components.dialogs.ErrorDialog
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.matrix.ui.roles.rememberReadableRoleColor
import kotlinx.collections.immutable.ImmutableList
import io.element.android.libraries.matrix.ui.R as MatrixUiR

@Composable
fun RolesListView(
    state: RolesListState,
    onBackClick: () -> Unit,
    onCreateClick: () -> Unit,
    onRoleClick: (roleId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                titleStr = stringResource(MatrixUiR.string.lattice_roles_title),
                navigationIcon = { BackButton(onClick = onBackClick) },
            )
        },
    ) { padding ->
        val roles = state.roles.dataOrNull()
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .fillMaxSize(),
        ) {
            item {
                Text(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    text = stringResource(R.string.screen_lattice_roles_description),
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
            if (state.canEdit && roles != null) {
                item {
                    Button(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        text = stringResource(R.string.screen_lattice_roles_create),
                        leadingIcon = IconSource.Vector(CompoundIcons.Plus()),
                        size = ButtonSize.Medium,
                        onClick = onCreateClick,
                    )
                }
            }
            when {
                roles == null && state.roles is AsyncData.Failure -> item { Message(stringResource(R.string.screen_lattice_roles_load_failed)) }
                roles == null -> item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                roles.isEmpty() -> item { Message(stringResource(R.string.screen_lattice_roles_empty)) }
                else -> roleRows(
                    roles = roles,
                    canEdit = state.canEdit,
                    onRoleClick = onRoleClick,
                    onMove = { id, up -> state.eventSink(RolesListEvent.Move(id, up)) },
                )
            }
        }
    }
    if (state.saveFailed) {
        ErrorDialog(
            content = stringResource(R.string.screen_lattice_roles_save_failed),
            onSubmit = { state.eventSink(RolesListEvent.DismissError) },
        )
    }
}

private fun LazyListScope.roleRows(
    roles: ImmutableList<RoleRow>,
    canEdit: Boolean,
    onRoleClick: (String) -> Unit,
    onMove: (String, Boolean) -> Unit,
) {
    items(roles, key = { it.role.id }) { row ->
        val index = roles.indexOf(row)
        RoleRowItem(
            row = row,
            canEdit = canEdit,
            canMoveUp = index > 0,
            canMoveDown = index < roles.lastIndex,
            onClick = { onRoleClick(row.role.id) },
            onMove = { up -> onMove(row.role.id, up) },
        )
    }
}

@Composable
private fun RoleRowItem(
    row: RoleRow,
    canEdit: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onMove: (up: Boolean) -> Unit,
) {
    val members = pluralStringResource(R.plurals.screen_lattice_roles_member_count, row.memberCount, row.memberCount)
    val supporting = if (row.role.hoist) "${stringResource(R.string.screen_lattice_roles_display_separately)} · $members" else members
    ListItem(
        leadingContent = ListItemContent.Custom { RoleDot(color = row.role.color, size = 14.dp) },
        content = {
            Text(
                text = row.role.name,
                color = rememberReadableRoleColor(row.role.color) ?: ElementTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = { Text(supporting) },
        trailingContent = if (canEdit) {
            ListItemContent.Custom {
                Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    IconButton(enabled = canMoveUp, onClick = { onMove(true) }) {
                        Icon(
                            imageVector = CompoundIcons.ChevronUp(),
                            contentDescription = stringResource(R.string.screen_lattice_roles_move_up, row.role.name),
                        )
                    }
                    IconButton(enabled = canMoveDown, onClick = { onMove(false) }) {
                        Icon(
                            imageVector = CompoundIcons.ChevronDown(),
                            contentDescription = stringResource(R.string.screen_lattice_roles_move_down, row.role.name),
                        )
                    }
                }
            }
        } else {
            null
        },
        onClick = if (canEdit) onClick else null,
    )
}

@Composable
private fun Message(text: String) {
    Text(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
        text = text,
        style = ElementTheme.typography.fontBodyMdRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

@PreviewsDayNight
@Composable
internal fun RolesListViewPreview(@PreviewParameter(RolesListStatePreviewParam::class) state: RolesListState) = ElementPreview {
    RolesListView(
        state = state,
        onBackClick = {},
        onCreateClick = {},
        onRoleClick = {},
    )
}
