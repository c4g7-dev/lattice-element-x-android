/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.libraries.core.extensions.toSafeLength
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.modifiers.onKeyboardContextMenuAction
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.ui.components.channels.ChannelKind
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelParticipant
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelParticipantsView
import io.element.android.libraries.matrix.ui.components.channels.imageVector
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList
import io.element.android.libraries.matrix.ui.R as MatrixUiR

/** The space between the list's edge and a row's pill, where the unread marker sits. */
private val RowInset = 8.dp
private val GlyphSize = 20.dp

/** Where a voice channel's people start, under its name: the inset, the pill's padding, the glyph and the gap. */
private val ParticipantsStart = RowInset + 8.dp + GlyphSize + 12.dp

/**
 * Lattice: a category's title in the channel list, as the desktop's section header: small, quiet, with a chevron that
 * turns when it is folded. A tap folds or unfolds it; folded with something new inside, it is brighter and has a dot.
 */
@Composable
internal fun ChannelCategoryHeader(
    entry: ChannelListEntry.Category,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotation by animateFloatAsState(targetValue = if (entry.isCollapsed) -90f else 0f, label = "categoryChevron")
    val showUnread = entry.isCollapsed && entry.hasUnread
    val stateText = stringResource(
        if (entry.isCollapsed) R.string.lattice_rail_category_a11y_collapsed else R.string.lattice_rail_category_a11y_expanded
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                heading()
                stateDescription = stateText
            }
            .padding(start = RowInset + 4.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = CompoundIcons.ChevronDown(),
            contentDescription = null,
            tint = if (showUnread) ElementTheme.colors.iconPrimary else ElementTheme.colors.iconTertiary,
            modifier = Modifier
                .size(16.dp)
                .rotate(rotation),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = entry.category.title(),
            style = ElementTheme.typography.fontBodySmMedium,
            color = if (showUnread) ElementTheme.colors.textPrimary else ElementTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (showUnread) {
            Spacer(modifier = Modifier.width(8.dp))
            UnreadIndicatorAtom(count = 0, dotIndicatorSize = 6.dp, color = ElementTheme.colors.textPrimary)
        }
    }
}

@Composable
private fun ChannelCategory.title(): String = when (this) {
    ChannelCategory.Invites -> stringResource(R.string.screen_roomlist_filter_invites)
    ChannelCategory.Favourites -> stringResource(R.string.screen_roomlist_filter_favourites)
    ChannelCategory.People -> stringResource(R.string.screen_roomlist_filter_people)
    ChannelCategory.TextChannels -> stringResource(MatrixUiR.string.lattice_channels_section_text)
    ChannelCategory.VoiceChannels -> stringResource(MatrixUiR.string.lattice_channels_section_voice)
    ChannelCategory.LowPriority -> stringResource(R.string.lattice_rail_category_low_priority)
}

/**
 * Lattice: a text channel or a conversation with a person in the channel list, as the desktop's row: a `#` (a person's
 * face for a conversation), the name, bright and bolder when something is new with a marker at the list's edge, and at
 * the end an `@` and the number when someone mentioned the user, the number of notifications otherwise, or a crossed
 * bell for a muted room. A tap opens the chat, a long press its menu.
 */
@Composable
internal fun ChannelRow(
    room: RoomListRoomSummary,
    showAllActivity: Boolean,
    onClick: (RoomListRoomSummary) -> Unit,
    eventSink: (RoomListEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val openMenu = { eventSink(RoomListEvent.ShowContextMenu(room)) }
    val isUnread = room.isUnreadInChannelList(showAllActivity)
    ChannelRowScaffold(
        isUnread = isUnread,
        onClick = { onClick(room) },
        onLongClick = openMenu,
        onClickLabel = null,
        modifier = modifier,
    ) {
        if (room.isDm) {
            Avatar(
                avatarData = room.avatarData.copy(size = AvatarSize.LatticeChannelPerson),
                avatarType = AvatarType.User,
            )
        } else {
            ChannelGlyph(kind = ChannelKind.Text, isBright = isUnread)
        }
        Spacer(modifier = Modifier.width(12.dp))
        ChannelName(name = room.name, isUnread = isUnread, modifier = Modifier.weight(1f))
        ChannelIndicators(room = room)
    }
}

/**
 * Lattice: a voice channel in the channel list, as the desktop's: a speaker, green while the user is in its call, the
 * name, and the people in the call under it. A tap joins the call, a long press opens its menu, where its chat is.
 */
@Composable
internal fun VoiceChannelListRow(
    room: RoomListRoomSummary,
    participants: ImmutableList<VoiceChannelParticipant>,
    isConnected: Boolean,
    showAllActivity: Boolean,
    eventSink: (RoomListEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isUnread = room.isUnreadInChannelList(showAllActivity)
    Column(modifier = modifier.fillMaxWidth()) {
        ChannelRowScaffold(
            isUnread = isUnread,
            onClick = { eventSink(RoomListEvent.JoinVoiceChannel(room.roomId)) },
            onLongClick = { eventSink(RoomListEvent.ShowContextMenu(room, isVoiceChannel = true)) },
            onClickLabel = stringResource(MatrixUiR.string.lattice_voice_channel_join),
        ) {
            ChannelGlyph(kind = ChannelKind.Voice, isBright = isUnread || isConnected, isConnected = isConnected)
            Spacer(modifier = Modifier.width(12.dp))
            ChannelName(
                name = room.name,
                isUnread = isUnread || isConnected,
                modifier = Modifier.weight(1f),
            )
            ChannelIndicators(room = room)
        }
        if (participants.isNotEmpty()) {
            VoiceChannelParticipantsView(
                participants = participants,
                contentPadding = PaddingValues(start = ParticipantsStart, end = 16.dp, bottom = 6.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelRowScaffold(
    isUnread: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onClickLabel: String?,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
    ) {
        // The marker at the list's edge, as the desktop's, for a row with something new.
        if (isUnread) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(4.dp)
                    .height(8.dp)
                    .background(ElementTheme.colors.textPrimary, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
            )
        }
        Row(
            modifier = Modifier
                .padding(horizontal = RowInset)
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(
                    onClick = onClick,
                    onClickLabel = onClickLabel,
                    onLongClick = onLongClick,
                    onLongClickLabel = stringResource(CommonStrings.action_open_context_menu),
                    indication = ripple(),
                    interactionSource = remember { MutableInteractionSource() },
                )
                .onKeyboardContextMenuAction { onLongClick() }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
    }
}

@Composable
private fun ChannelGlyph(
    kind: ChannelKind,
    isBright: Boolean,
    isConnected: Boolean = false,
) {
    Icon(
        imageVector = kind.imageVector(),
        // The channel's name, next to it, says what it is.
        contentDescription = null,
        tint = when {
            isConnected -> ElementTheme.colors.iconSuccessPrimary
            isBright -> ElementTheme.colors.iconSecondary
            else -> ElementTheme.colors.iconTertiary
        },
        modifier = Modifier.size(GlyphSize),
    )
}

@Composable
private fun ChannelName(
    name: String?,
    isUnread: Boolean,
    modifier: Modifier = Modifier,
) {
    Text(
        text = name?.toSafeLength(ellipsize = true) ?: stringResource(id = CommonStrings.common_no_room_name),
        style = if (isUnread) ElementTheme.typography.fontBodyLgMedium else ElementTheme.typography.fontBodyLgRegular,
        color = if (isUnread) ElementTheme.colors.textPrimary else ElementTheme.colors.textSecondary,
        fontStyle = FontStyle.Italic.takeIf { name == null },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Whether a row is drawn as having something new, bright and bolder with a marker at the list's edge: notifications
 * or a mention, or a room marked unread, as in Element X's list; with Element X's "Show all activity", any new message
 * in a room that is not muted.
 */
internal fun RoomListRoomSummary.isUnreadInChannelList(showAllActivity: Boolean): Boolean =
    isHighlighted || showAllActivity && numberOfUnreadMessages > 0 && userDefinedNotificationMode != RoomNotificationMode.MUTE

/**
 * What the end of a row says: a muted room's crossed bell, or an `@` for a mention and the number of notifications,
 * as the desktop's. A row with only new messages says it with its marker and its name.
 */
@Composable
private fun ChannelIndicators(room: RoomListRoomSummary) {
    val isMuted = room.userDefinedNotificationMode == RoomNotificationMode.MUTE
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 8.dp),
    ) {
        when {
            isMuted -> Icon(
                imageVector = CompoundIcons.NotificationsOffSolid(),
                contentDescription = stringResource(CommonStrings.a11y_notifications_muted),
                tint = ElementTheme.colors.iconQuaternary,
                modifier = Modifier.size(16.dp),
            )
            room.numberOfUnreadNotifications > 0 || room.numberOfUnreadMentions > 0 -> {
                if (room.numberOfUnreadMentions > 0) {
                    Icon(
                        imageVector = CompoundIcons.Mention(),
                        contentDescription = stringResource(CommonStrings.a11y_notifications_new_mentions),
                        tint = ElementTheme.colors.iconAccentPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                UnreadIndicatorAtom(
                    count = maxOf(room.numberOfUnreadNotifications, room.numberOfUnreadMentions),
                    contentDescription = stringResource(CommonStrings.a11y_notifications_new_messages),
                )
            }
        }
    }
}
