/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.latticeroles.impl.R
import io.element.android.features.latticeroles.impl.RoleDot
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.designsystem.components.ProgressDialog
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.designsystem.components.dialogs.ErrorDialog
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ListItemStyle
import io.element.android.libraries.designsystem.theme.components.ListSectionHeader
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.designsystem.theme.components.TextFieldValidity
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.matrix.api.roles.LatticeRolesWriter
import io.element.android.libraries.matrix.ui.components.MatrixUserRow
import io.element.android.libraries.matrix.ui.roles.rememberReadableRoleColor
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList
import io.element.android.libraries.matrix.ui.R as MatrixUiR

@Composable
fun RoleEditorView(
    state: RoleEditorState,
    onBackClick: () -> Unit,
    onAddMembersClick: (roleId: String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(state.isDone) {
        if (state.isDone) latestOnDone()
    }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                titleStr = stringResource(if (state.roleId == null) R.string.screen_lattice_roles_new_title else R.string.screen_lattice_roles_edit_title),
                navigationIcon = { BackButton(onClick = onBackClick) },
                actions = {
                    if (state.canEdit) {
                        TextButton(
                            text = stringResource(CommonStrings.action_save),
                            enabled = state.canSave,
                            onClick = { state.eventSink(RoleEditorEvent.Save) },
                        )
                    }
                },
            )
        },
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            Column(
                modifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
            ) {
                RolePreview(name = state.name, color = state.color)
                NameField(state)
                ColourSection(state)
                ListItem(
                    content = { Text(stringResource(R.string.screen_lattice_roles_display_separately)) },
                    supportingContent = { Text(stringResource(R.string.screen_lattice_roles_display_separately_description)) },
                    trailingContent = ListItemContent.Switch(checked = state.hoist, enabled = state.canEdit),
                    enabled = state.canEdit,
                    onClick = { state.eventSink(RoleEditorEvent.SetHoist(!state.hoist)) },
                )
                MembersSection(state = state, onAddMembersClick = onAddMembersClick)
                if (state.roleId != null && state.canEdit) {
                    ListItem(
                        modifier = Modifier.padding(top = 8.dp),
                        content = { Text(stringResource(R.string.screen_lattice_roles_delete_role)) },
                        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Delete())),
                        style = ListItemStyle.Destructive,
                        onClick = { state.eventSink(RoleEditorEvent.AskDelete) },
                    )
                }
            }
        }
    }
    Dialogs(state)
}

/** The role as it will look: its dot and its name in its colour, made readable on the theme's background. */
@Composable
private fun RolePreview(name: String, color: Int?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RoleDot(color = color, size = 16.dp)
        Text(
            text = name.trim().ifEmpty { stringResource(R.string.screen_lattice_roles_new_title) },
            style = ElementTheme.typography.fontHeadingSmMedium,
            color = rememberReadableRoleColor(color) ?: ElementTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NameField(state: RoleEditorState) {
    val error = when (state.nameError) {
        RoleNameError.Empty -> stringResource(R.string.screen_lattice_roles_name_empty)
        RoleNameError.TooLong -> stringResource(R.string.screen_lattice_roles_name_too_long)
        null -> null
    }
    TextField(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        value = state.name,
        onValueChange = { state.eventSink(RoleEditorEvent.SetName(it)) },
        label = stringResource(R.string.screen_lattice_roles_name_label),
        supportingText = error,
        validity = if (error != null) TextFieldValidity.Invalid else TextFieldValidity.None,
        enabled = state.canEdit,
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColourSection(state: RoleEditorState) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = stringResource(R.string.screen_lattice_roles_colour_label),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textPrimary,
        )
        FlowRow(
            modifier = Modifier.padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Swatch(color = null, selected = state.color == null, enabled = state.canEdit, onClick = { state.eventSink(RoleEditorEvent.SetColor(null)) })
            state.palette.forEach { color ->
                Swatch(color = color, selected = state.color == color, enabled = state.canEdit, onClick = { state.eventSink(RoleEditorEvent.SetColor(color)) })
            }
        }
        TextField(
            modifier = Modifier.fillMaxWidth(),
            value = state.customHex,
            onValueChange = { state.eventSink(RoleEditorEvent.SetCustomHex(it)) },
            label = stringResource(R.string.screen_lattice_roles_custom_colour),
            placeholder = "#6875f5",
            supportingText = if (state.customHexInvalid) stringResource(R.string.screen_lattice_roles_custom_invalid) else null,
            validity = if (state.customHexInvalid) TextFieldValidity.Invalid else TextFieldValidity.None,
            // The field's row puts its icon at the top: the dot is centred on the line of text
            leadingIcon = {
                Box(modifier = Modifier.height(22.dp), contentAlignment = Alignment.Center) { RoleDot(color = state.color) }
            },
            enabled = state.canEdit,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
        )
    }
}

/** One colour to choose, or "No colour" for null: a disc, ringed when it is the chosen one. */
@Composable
private fun Swatch(
    color: Int?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val description = if (color == null) {
        stringResource(R.string.screen_lattice_roles_no_colour)
    } else {
        stringResource(R.string.screen_lattice_roles_colour_a11y, LatticeRolesWriter.formatColor(color))
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .border(
                border = BorderStroke(2.dp, if (selected) ElementTheme.colors.borderInteractivePrimary else ElementTheme.colors.bgCanvasDefault),
                shape = CircleShape,
            )
            .padding(4.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (color == null) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .border(BorderStroke(1.dp, ElementTheme.colors.borderInteractiveSecondary), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    modifier = Modifier.size(18.dp),
                    imageVector = CompoundIcons.Block(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconSecondary,
                )
            }
        } else {
            RoleDot(color = color, size = 32.dp)
            if (selected) {
                Icon(
                    modifier = Modifier.size(18.dp),
                    imageVector = CompoundIcons.Check(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconOnSolidPrimary,
                )
            }
        }
    }
}

@Composable
private fun MembersSection(
    state: RoleEditorState,
    onAddMembersClick: (String) -> Unit,
) {
    val roleId = state.roleId
    ListSectionHeader(
        title = stringResource(R.string.screen_lattice_roles_members_title, state.members.size),
        hasDivider = true,
    )
    if (roleId == null) {
        Hint(stringResource(R.string.screen_lattice_roles_members_after_save))
        return
    }
    if (state.canAssign) {
        ListItem(
            content = { Text(stringResource(R.string.screen_lattice_roles_add_members)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.UserAdd())),
            onClick = { onAddMembersClick(roleId) },
        )
    }
    if (state.members.isEmpty()) {
        Hint(stringResource(R.string.screen_lattice_roles_members_empty))
    } else {
        MemberRows(state.members, canRemove = state.canAssign, onRemove = { state.eventSink(RoleEditorEvent.RemoveMember(it.user.userId)) })
    }
}

@Composable
private fun MemberRows(
    members: ImmutableList<RoleMemberItem>,
    canRemove: Boolean,
    onRemove: (RoleMemberItem) -> Unit,
) {
    members.forEach { member ->
        MatrixUserRow(
            matrixUser = member.user,
            trailingContent = if (canRemove) {
                @Composable {
                    if (member.isPending) {
                        CircularProgressIndicator(modifier = Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = { onRemove(member) }) {
                            Icon(
                                imageVector = CompoundIcons.Close(),
                                contentDescription = stringResource(
                                    R.string.screen_lattice_roles_remove_member,
                                    member.user.displayName ?: member.user.userId.value,
                                ),
                            )
                        }
                    }
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        text = text,
        style = ElementTheme.typography.fontBodyMdRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

@Composable
private fun Dialogs(state: RoleEditorState) {
    state.deleteConfirmation?.let { confirmation ->
        ConfirmationDialog(
            title = stringResource(R.string.screen_lattice_roles_delete_confirm_title, confirmation.name),
            content = pluralStringResource(R.plurals.screen_lattice_roles_delete_confirm_body, confirmation.memberCount, confirmation.memberCount),
            submitText = stringResource(R.string.screen_lattice_roles_delete_role),
            destructiveSubmit = true,
            onSubmitClick = { state.eventSink(RoleEditorEvent.ConfirmDelete) },
            onDismiss = { state.eventSink(RoleEditorEvent.CancelDelete) },
        )
    }
    when (state.saveAction) {
        AsyncAction.Loading -> ProgressDialog()
        is AsyncAction.Failure -> ErrorDialog(
            content = stringResource(R.string.screen_lattice_roles_save_failed),
            onSubmit = { state.eventSink(RoleEditorEvent.DismissError) },
        )
        else -> Unit
    }
    if (state.memberChangeFailed) {
        ErrorDialog(
            content = stringResource(MatrixUiR.string.lattice_roles_assign_failed),
            onSubmit = { state.eventSink(RoleEditorEvent.DismissError) },
        )
    }
}

@PreviewsDayNight
@Composable
internal fun RoleEditorViewPreview(@PreviewParameter(RoleEditorStatePreviewParam::class) state: RoleEditorState) = ElementPreview {
    RoleEditorView(
        state = state,
        onBackClick = {},
        onAddMembersClick = {},
        onDone = {},
    )
}
