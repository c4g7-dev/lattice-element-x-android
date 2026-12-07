/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.members

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.latticeroles.impl.R
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.designsystem.components.ProgressDialog
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.components.dialogs.ErrorDialog
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.SearchField
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.matrix.ui.components.CheckableUserRow
import io.element.android.libraries.matrix.ui.components.CheckableUserRowData
import io.element.android.libraries.matrix.ui.model.getAvatarData
import io.element.android.libraries.matrix.ui.model.getBestName

@Composable
fun AddRoleMembersView(
    state: AddRoleMembersState,
    onBackClick: () -> Unit,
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
                titleStr = stringResource(R.string.screen_lattice_roles_add_members),
                navigationIcon = { BackButton(onClick = onBackClick) },
                actions = {
                    TextButton(
                        text = stringResource(R.string.screen_lattice_roles_add),
                        enabled = state.canAdd,
                        onClick = { state.eventSink(AddRoleMembersEvent.Add) },
                    )
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize(),
        ) {
            SearchField(
                state = state.searchQuery,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = stringResource(R.string.screen_lattice_roles_search_placeholder),
            )
            val candidates = state.candidates.dataOrNull()
            when {
                candidates == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                !state.hasCandidates -> Hint(stringResource(R.string.screen_lattice_roles_everyone_has_it))
                candidates.isEmpty() -> Hint(stringResource(R.string.screen_lattice_roles_no_matches))
                else -> LazyColumn {
                    items(candidates, key = { it.userId.value }) { user ->
                        CheckableUserRow(
                            checked = user.userId in state.selected,
                            onCheckedChange = { state.eventSink(AddRoleMembersEvent.ToggleMember(user.userId)) },
                            data = CheckableUserRowData.Resolved(
                                avatarData = user.getAvatarData(AvatarSize.UserListItem),
                                name = user.getBestName(),
                                subtext = user.userId.value.takeIf { user.displayName != null },
                            ),
                        )
                    }
                }
            }
        }
    }
    when (state.addAction) {
        AsyncAction.Loading -> ProgressDialog()
        is AsyncAction.Failure -> ErrorDialog(
            content = stringResource(R.string.screen_lattice_roles_add_failed),
            onSubmit = { state.eventSink(AddRoleMembersEvent.DismissError) },
        )
        else -> Unit
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
        text = text,
        style = ElementTheme.typography.fontBodyMdRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

@PreviewsDayNight
@Composable
internal fun AddRoleMembersViewPreview(@PreviewParameter(AddRoleMembersStatePreviewParam::class) state: AddRoleMembersState) = ElementPreview {
    AddRoleMembersView(
        state = state,
        onBackClick = {},
        onDone = {},
    )
}
