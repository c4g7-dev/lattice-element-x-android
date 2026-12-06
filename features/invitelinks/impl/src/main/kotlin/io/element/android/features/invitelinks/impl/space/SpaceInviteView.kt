/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.space

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.invitelinks.impl.R
import io.element.android.features.invitelinks.impl.links.InviteLinkSettings
import io.element.android.features.invitelinks.impl.service.InviteErrorKind
import io.element.android.features.invitelinks.impl.ui.expiryChoiceText
import io.element.android.features.invitelinks.impl.ui.inviteErrorText
import io.element.android.features.invitelinks.impl.ui.lifetimeText
import io.element.android.features.invitelinks.impl.ui.maxUsesChoiceText
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.components.preferences.DropdownOption
import io.element.android.libraries.designsystem.components.preferences.PreferenceDropdown
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.matrix.ui.room.address.RoomAddressField
import io.element.android.libraries.matrix.ui.room.address.RoomAddressValidity
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.toImmutableList

/**
 * Lattice: "Invite friends to <Space>": a search for people to invite by name, then the space's invite link, as the
 * desktop's dialog.
 */
@Composable
fun SpaceInviteView(
    state: SpaceInviteState,
    onBackClick: () -> Unit,
    onSearchClick: () -> Unit,
    onShareClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spaceName = state.spaceName ?: stringResource(R.string.lattice_invites_unnamed_space)
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                titleStr = stringResource(R.string.lattice_invites_title, spaceName),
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
            if (state.canInviteByName) {
                SearchPeopleField(onClick = onSearchClick)
            }
            when (val mode = state.mode) {
                SpaceInviteMode.Loading -> LoadingRow()
                is SpaceInviteMode.Link -> LinkContent(
                    mode = mode,
                    isLinkCopied = state.isLinkCopied,
                    isAddressCopied = state.isAddressCopied,
                    eventSink = state.eventSink,
                    onShareClick = onShareClick,
                )
                is SpaceInviteMode.TurnOn -> {
                    Note(stringResource(R.string.lattice_invites_turn_on_text, spaceName))
                    Button(
                        text = stringResource(if (mode.isWorking) R.string.lattice_invites_turning_on else R.string.lattice_invites_turn_on),
                        showProgress = mode.isWorking,
                        onClick = { state.eventSink(SpaceInviteEvent.TurnOn) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    mode.error?.let { ErrorText(it) }
                }
                SpaceInviteMode.AskAdmin -> Note(stringResource(R.string.lattice_invites_ask_admin))
                is SpaceInviteMode.Address -> AddressContent(
                    addressLink = mode.addressLink,
                    isCopied = state.isLinkCopied,
                    eventSink = state.eventSink,
                    onShareClick = onShareClick,
                )
                is SpaceInviteMode.CreateAddress -> CreateAddressContent(mode = mode, eventSink = state.eventSink)
                SpaceInviteMode.Private -> Note(stringResource(R.string.lattice_invites_private_no_service))
                is SpaceInviteMode.Failed -> {
                    ErrorText(mode.error)
                    OutlinedButton(
                        text = stringResource(CommonStrings.action_retry),
                        onClick = { state.eventSink(SpaceInviteEvent.Retry) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Looks like a search field; opens Element's invite screen, which searches. */
@Composable
private fun SearchPeopleField(onClick: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth()) {
        TextField(
            value = "",
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            placeholder = stringResource(R.string.lattice_invites_search_placeholder),
            leadingIcon = {
                Icon(
                    imageVector = CompoundIcons.Search(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconSecondary,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(onClick = onClick)
        )
    }
}

@Composable
private fun LoadingRow() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(
            text = stringResource(R.string.lattice_invites_loading),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun ColumnScope.LinkContent(
    mode: SpaceInviteMode.Link,
    isLinkCopied: Boolean,
    isAddressCopied: Boolean,
    eventSink: (SpaceInviteEvent) -> Unit,
    onShareClick: (String) -> Unit,
) {
    Heading(stringResource(R.string.lattice_invites_link_heading))
    LinkField(label = stringResource(R.string.lattice_invites_link_label), value = mode.url)
    CopyAndShareRow(
        isCopied = isLinkCopied,
        onCopyClick = { eventSink(SpaceInviteEvent.CopyLink) },
        onShareClick = { onShareClick(mode.url) },
    )
    Note(lifetimeText(mode.remainingTime, mode.settings.maxUses))
    val editor = mode.editor
    if (editor == null) {
        TextButton(
            text = stringResource(R.string.lattice_invites_edit_link),
            size = ButtonSize.Medium,
            onClick = { eventSink(SpaceInviteEvent.OpenEditor) },
            modifier = Modifier.align(Alignment.Start),
        )
    } else {
        LinkEditor(editor = editor, isBusy = mode.isBusy, eventSink = eventSink)
    }
    mode.error?.let { ErrorText(it) }
    if (mode.addressLink != null) {
        TextButton(
            text = stringResource(if (isAddressCopied) R.string.lattice_invites_address_copied else R.string.lattice_invites_address_instead),
            size = ButtonSize.Medium,
            onClick = { eventSink(SpaceInviteEvent.CopyAddress) },
            modifier = Modifier.align(Alignment.Start),
        )
    }
}

private data class ExpiryOption(val expiresInS: Long?) : DropdownOption {
    @Composable
    override fun getText(): String = expiryChoiceText(expiresInS)
}

private data class MaxUsesOption(val maxUses: Long?) : DropdownOption {
    @Composable
    override fun getText(): String = maxUsesChoiceText(maxUses)
}

@Composable
private fun LinkEditor(
    editor: InviteLinkSettings,
    isBusy: Boolean,
    eventSink: (SpaceInviteEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(stringResource(R.string.lattice_invites_edit_link))
        PreferenceDropdown(
            title = stringResource(R.string.lattice_invites_expire_after),
            selectedOption = ExpiryOption(editor.expiresInS),
            options = InviteLinkSettings.EXPIRY_CHOICES.map { ExpiryOption(it) }.toImmutableList(),
            onSelectOption = { eventSink(SpaceInviteEvent.SetExpiry(it.expiresInS)) },
            enabled = !isBusy,
        )
        PreferenceDropdown(
            title = stringResource(R.string.lattice_invites_max_uses),
            selectedOption = MaxUsesOption(editor.maxUses),
            options = InviteLinkSettings.MAX_USES_CHOICES.map { MaxUsesOption(it) }.toImmutableList(),
            onSelectOption = { eventSink(SpaceInviteEvent.SetMaxUses(it.maxUses)) },
            enabled = !isBusy,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                text = stringResource(CommonStrings.action_cancel),
                size = ButtonSize.Medium,
                enabled = !isBusy,
                onClick = { eventSink(SpaceInviteEvent.CloseEditor) },
            )
            Button(
                text = stringResource(R.string.lattice_invites_generate),
                size = ButtonSize.Medium,
                showProgress = isBusy,
                onClick = { eventSink(SpaceInviteEvent.Generate) },
            )
        }
    }
}

@Composable
private fun ColumnScope.AddressContent(
    addressLink: String,
    isCopied: Boolean,
    eventSink: (SpaceInviteEvent) -> Unit,
    onShareClick: (String) -> Unit,
) {
    Heading(stringResource(R.string.lattice_invites_address_heading))
    LinkField(label = stringResource(R.string.lattice_invites_address_label), value = addressLink)
    CopyAndShareRow(
        isCopied = isCopied,
        onCopyClick = { eventSink(SpaceInviteEvent.CopyLink) },
        onShareClick = { onShareClick(addressLink) },
    )
    Note(stringResource(R.string.lattice_invites_address_note))
}

@Composable
private fun ColumnScope.CreateAddressContent(
    mode: SpaceInviteMode.CreateAddress,
    eventSink: (SpaceInviteEvent) -> Unit,
) {
    if (!mode.canCreate) {
        Note(stringResource(R.string.lattice_invites_no_address_admin))
        return
    }
    Note(stringResource(R.string.lattice_invites_create_address_text))
    RoomAddressField(
        address = mode.localpart,
        homeserverName = mode.serverName,
        addressValidity = if (mode.error == InviteErrorKind.AddressTaken) RoomAddressValidity.NotAvailable else RoomAddressValidity.Unknown,
        onAddressChange = { eventSink(SpaceInviteEvent.UpdateLocalpart(it)) },
        label = stringResource(R.string.lattice_invites_address_label),
        supportingText = stringResource(R.string.lattice_invites_address_note),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        text = stringResource(R.string.lattice_invites_create_address),
        enabled = mode.localpart.isNotBlank(),
        showProgress = mode.isWorking,
        onClick = { eventSink(SpaceInviteEvent.CreateAddress) },
        modifier = Modifier.fillMaxWidth(),
    )
    mode.error?.takeIf { it != InviteErrorKind.AddressTaken }?.let { ErrorText(it) }
}

/** The whole link, wrapped, so the code at its end shows. */
@Composable
private fun LinkField(label: String, value: String) {
    TextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        label = label,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CopyAndShareRow(
    isCopied: Boolean,
    onCopyClick: () -> Unit,
    onShareClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            text = stringResource(if (isCopied) R.string.lattice_invites_copied else R.string.lattice_invites_copy),
            leadingIcon = IconSource.Vector(if (isCopied) CompoundIcons.Check() else CompoundIcons.Copy()),
            size = ButtonSize.Medium,
            onClick = onCopyClick,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            text = stringResource(R.string.lattice_invites_share),
            leadingIcon = IconSource.Vector(CompoundIcons.ShareAndroid()),
            size = ButtonSize.Medium,
            onClick = onShareClick,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodyLgMedium,
        color = ElementTheme.colors.textPrimary,
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodyMdRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

@Composable
private fun ErrorText(kind: InviteErrorKind) {
    Text(
        text = inviteErrorText(kind),
        style = ElementTheme.typography.fontBodyMdRegular,
        color = ElementTheme.colors.textCriticalPrimary,
    )
}

@PreviewsDayNight
@Composable
internal fun SpaceInviteViewPreview(@PreviewParameter(SpaceInviteStatePreviewParam::class) state: SpaceInviteState) = ElementPreview {
    SpaceInviteView(
        state = state,
        onBackClick = {},
        onSearchClick = {},
        onShareClick = {},
    )
}
