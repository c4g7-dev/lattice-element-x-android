/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.libraries.core.extensions.toSafeLength
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.modifiers.onKeyboardContextMenuAction
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.roomListRoomName
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.ui.components.channels.ChannelIcon
import io.element.android.libraries.matrix.ui.components.channels.ChannelKind
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelParticipant
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelParticipantsView
import io.element.android.libraries.matrix.ui.components.channels.aVoiceChannelParticipant
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import io.element.android.libraries.matrix.ui.R as MatrixUiR

/**
 * Lattice: a voice channel in the room list, as on the desktop: a speaker where a room has its avatar, green while the
 * user is in its call, and who is in the call listed under it. A tap joins the call without opening the room; a long
 * press opens the menu, where its chat is.
 */
@Composable
internal fun VoiceChannelRow(
    room: RoomListRoomSummary,
    participants: ImmutableList<VoiceChannelParticipant>,
    isConnected: Boolean,
    showUnreadCount: Boolean,
    showAllActivity: Boolean,
    eventSink: (RoomListEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val openMenu = { eventSink(RoomListEvent.ShowContextMenu(room, isVoiceChannel = true)) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { eventSink(RoomListEvent.JoinVoiceChannel(room.roomId)) },
                onClickLabel = stringResource(MatrixUiR.string.lattice_voice_channel_join),
                onLongClick = openMenu,
                onLongClickLabel = stringResource(CommonStrings.action_open_context_menu),
                indication = ripple(),
                interactionSource = remember { MutableInteractionSource() },
            )
            .onKeyboardContextMenuAction { openMenu() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelIcon(kind = ChannelKind.Voice, isConnected = isConnected)
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = room.name?.toSafeLength(ellipsize = true) ?: stringResource(id = CommonStrings.common_no_room_name),
                    style = ElementTheme.typography.fontBodyLgMedium,
                    color = ElementTheme.colors.roomListRoomName,
                    fontStyle = FontStyle.Italic.takeIf { room.name == null },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        isConnected -> stringResource(MatrixUiR.string.lattice_voice_channel_connected)
                        participants.isNotEmpty() -> pluralStringResource(
                            MatrixUiR.plurals.lattice_voice_channel_people,
                            participants.size,
                            participants.size,
                        )
                        else -> stringResource(MatrixUiR.string.lattice_voice_channel_join)
                    },
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = if (isConnected) ElementTheme.colors.textSuccessPrimary else ElementTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Its chat's unread messages, as for any room.
            if (room.hasNewContent && room.userDefinedNotificationMode != RoomNotificationMode.MUTE) {
                Spacer(modifier = Modifier.width(16.dp))
                UnreadIndicatorAtom(
                    color = if (room.isHighlighted) ElementTheme.colors.textActionAccent else ElementTheme.colors.iconQuaternary,
                    count = room.unreadIndicatorCount(showUnreadCount = showUnreadCount, showAllActivity = showAllActivity),
                    contentDescription = stringResource(CommonStrings.a11y_notifications_new_messages),
                )
            }
        }
        if (participants.isNotEmpty()) {
            VoiceChannelParticipantsView(
                participants = participants,
                // Under the channel's name.
                contentPadding = PaddingValues(start = 84.dp, end = 16.dp, bottom = 11.dp),
            )
        }
    }
}

@PreviewsDayNight
@Composable
internal fun VoiceChannelRowPreview() = ElementPreview {
    Column {
        VoiceChannelRow(
            room = aRoomListRoomSummary(name = "Lounge", isVoiceChannel = true),
            participants = persistentListOf(),
            isConnected = false,
            showUnreadCount = false,
            showAllActivity = false,
            eventSink = {},
        )
        HorizontalDivider()
        VoiceChannelRow(
            room = aRoomListRoomSummary(name = "Games", isVoiceChannel = true, numberOfUnreadMessages = 2),
            participants = persistentListOf(
                aVoiceChannelParticipant("@ada:example.org", "Ada"),
                aVoiceChannelParticipant("@bob:example.org", "Bob"),
            ),
            isConnected = false,
            showUnreadCount = false,
            showAllActivity = false,
            eventSink = {},
        )
        HorizontalDivider()
        VoiceChannelRow(
            room = aRoomListRoomSummary(name = "Stand-up", isVoiceChannel = true),
            participants = persistentListOf(
                aVoiceChannelParticipant("@ada:example.org", "Ada", isSpeaking = true),
                aVoiceChannelParticipant("@bob:example.org", "Bob", isMuted = true, isSharingScreen = true),
                aVoiceChannelParticipant("@me:example.org", "Charlie", isMuted = true, isDeafened = true),
            ),
            isConnected = true,
            showUnreadCount = false,
            showAllActivity = false,
            eventSink = {},
        )
    }
}
