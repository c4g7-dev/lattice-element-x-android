/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.preferences.PreferenceCategory
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text

/**
 * Lattice: Settings, Chat. The link previews, and what a video playing in its card does when its chat is left, as on
 * the desktop.
 */
@Composable
fun ChatSettingsView(
    state: ChatSettingsState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PreferencePage(
        modifier = modifier,
        onBackClick = onBackClick,
        title = stringResource(R.string.screen_chat_settings_title),
    ) {
        val settings = state.linkPreviews ?: return@PreferencePage
        PreferenceCategory(
            title = stringResource(R.string.screen_chat_settings_link_previews_section),
            showTopDivider = false,
        ) {
            ListItem(
                content = { Text(stringResource(R.string.screen_chat_settings_show_link_previews)) },
                supportingContent = { Text(stringResource(R.string.screen_chat_settings_show_link_previews_description)) },
                trailingContent = ListItemContent.Switch(checked = settings.showPreviews),
                onClick = { state.eventSink(ChatSettingsEvent.SetShowLinkPreviews(!settings.showPreviews)) },
            )
            ListItem(
                content = { Text(stringResource(R.string.screen_chat_settings_only_sender_link_previews)) },
                supportingContent = {
                    Text(
                        stringResource(
                            if (settings.onlySenderPreviewsInEncryptedRooms) {
                                R.string.screen_chat_settings_only_sender_link_previews_on
                            } else {
                                R.string.screen_chat_settings_only_sender_link_previews_off
                            }
                        )
                    )
                },
                trailingContent = ListItemContent.Switch(
                    checked = settings.onlySenderPreviewsInEncryptedRooms,
                    enabled = settings.showPreviews,
                ),
                enabled = settings.showPreviews,
                onClick = {
                    state.eventSink(ChatSettingsEvent.SetOnlySenderLinkPreviewsInEncryptedRooms(!settings.onlySenderPreviewsInEncryptedRooms))
                },
            )
            ListItem(
                content = { Text(stringResource(R.string.screen_chat_settings_send_link_previews)) },
                supportingContent = { Text(stringResource(R.string.screen_chat_settings_send_link_previews_description)) },
                trailingContent = ListItemContent.Switch(checked = settings.sendPreviews),
                onClick = { state.eventSink(ChatSettingsEvent.SetSendLinkPreviews(!settings.sendPreviews)) },
            )
            // Videos play in the cards: without cards, nothing to pop out
            ListItem(
                content = { Text(stringResource(R.string.screen_chat_settings_pop_out_playing_video)) },
                supportingContent = { Text(stringResource(R.string.screen_chat_settings_pop_out_playing_video_description)) },
                trailingContent = ListItemContent.Switch(
                    checked = settings.popOutPlayingVideoOnLeave,
                    enabled = settings.showPreviews,
                ),
                enabled = settings.showPreviews,
                onClick = { state.eventSink(ChatSettingsEvent.SetPopOutPlayingVideoOnLeave(!settings.popOutPlayingVideoOnLeave)) },
            )
        }
    }
}

@PreviewsDayNight
@Composable
internal fun ChatSettingsViewPreview(@PreviewParameter(ChatSettingsStatePreviewParam::class) state: ChatSettingsState) = ElementPreview {
    ChatSettingsView(
        state = state,
        onBackClick = {},
    )
}
