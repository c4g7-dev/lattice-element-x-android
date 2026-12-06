/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.join

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.invitelinks.impl.R
import io.element.android.features.invitelinks.impl.service.InvitePreview
import io.element.android.features.invitelinks.impl.ui.inviteErrorText
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.designsystem.theme.components.TextFieldValidity
import io.element.android.libraries.designsystem.theme.components.TopAppBar

/**
 * Lattice: "Join with an invite link": a field for the link, the preview of its space, then Join.
 */
@Composable
fun JoinInviteLinkView(
    state: JoinInviteLinkState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                titleStr = stringResource(R.string.lattice_invites_join_title),
                navigationIcon = { BackButton(onClick = onBackClick) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LinkField(state = state)
            state.preview?.let { SpacePreview(it) }
            state.foreignHost?.let {
                Text(
                    text = stringResource(R.string.lattice_invites_join_from_host, it),
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
            state.error?.let {
                Text(
                    text = inviteErrorText(it),
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textCriticalPrimary,
                )
            }
            val isJoining = state.status == JoinInviteLinkStatus.Joining
            Button(
                text = stringResource(
                    when {
                        isJoining -> R.string.lattice_invites_joining
                        state.isAddress -> R.string.lattice_invites_join_by_address
                        else -> R.string.lattice_invites_join
                    }
                ),
                enabled = state.canJoin || isJoining,
                showProgress = isJoining || state.status == JoinInviteLinkStatus.Loading,
                onClick = { state.eventSink(JoinInviteLinkEvent.Join) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun LinkField(state: JoinInviteLinkState) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (state.text.isEmpty()) focusRequester.requestFocus()
    }
    TextField(
        value = state.text,
        onValueChange = { state.eventSink(JoinInviteLinkEvent.UpdateText(it)) },
        label = stringResource(R.string.lattice_invites_join_field_label),
        placeholder = "https://example.org/invite/…",
        supportingText = stringResource(
            when (state.status) {
                JoinInviteLinkStatus.NotALink -> R.string.lattice_invites_join_not_a_link
                JoinInviteLinkStatus.Loading -> R.string.lattice_invites_join_loading
                else -> R.string.lattice_invites_join_hint
            }
        ),
        validity = if (state.status == JoinInviteLinkStatus.NotALink) TextFieldValidity.Invalid else TextFieldValidity.None,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(onGo = { state.eventSink(JoinInviteLinkEvent.Join) }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
    )
}

@Composable
private fun SpacePreview(preview: InvitePreview) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.lattice_invites_invited_to),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )
        Text(
            text = preview.name ?: stringResource(R.string.lattice_invites_unnamed_space),
            style = ElementTheme.typography.fontHeadingSmMedium,
            color = ElementTheme.colors.textPrimary,
        )
        preview.topic?.let {
            Text(
                text = it,
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        preview.memberCount?.let {
            val count = it.toInt()
            Text(
                text = pluralStringResource(R.plurals.lattice_invites_members, count, count),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
            )
        }
    }
}

@PreviewsDayNight
@Composable
internal fun JoinInviteLinkViewPreview(@PreviewParameter(JoinInviteLinkStatePreviewParam::class) state: JoinInviteLinkState) = ElementPreview {
    JoinInviteLinkView(
        state = state,
        onBackClick = {},
    )
}
