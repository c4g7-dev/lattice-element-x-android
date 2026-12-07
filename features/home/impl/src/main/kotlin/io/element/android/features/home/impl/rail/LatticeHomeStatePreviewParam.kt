/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.features.home.impl.HomeState
import io.element.android.features.home.impl.HomeView
import io.element.android.features.home.impl.aHomeState
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.features.home.impl.roomlist.LatticeChannelList
import io.element.android.features.home.impl.roomlist.aRoomListState
import io.element.android.features.home.impl.roomlist.aRoomsContentState
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelsState
import io.element.android.libraries.matrix.ui.components.channels.aVoiceChannelParticipant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList

/**
 * Lattice: the home screen in the Lattice layout, with made-up people and rooms: Home with the user's conversations
 * and the rooms in no space, then the space Harbour with its categories, a voice channel with people in it and a
 * folded category with something new.
 */
open class LatticeHomeStatePreviewParam : PreviewParameterProvider<HomeState> {
    override val values: Sequence<HomeState>
        get() = sequenceOf(
            aLatticeHomeState(inHarbour = false),
            aLatticeHomeState(inHarbour = true),
        )
}

@Preview(name = "Day", widthDp = 412, heightDp = 860)
@Preview(name = "Night", widthDp = 412, heightDp = 860, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun HomeViewLatticePreview(@PreviewParameter(LatticeHomeStatePreviewParam::class) state: HomeState) = ElementPreview {
    HomeView(
        homeState = state,
        onRoomClick = { _, _ -> },
        onSettingsClick = {},
        onAddAccountClick = {},
        onSwitchToAccount = {},
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
        onStartChatClick = {},
        onCreateSpaceClick = {},
        onRoomSettingsClick = {},
        onReportRoomClick = {},
        onMenuActionClick = {},
        onDeclineInviteAndBlockUser = {},
        acceptDeclineInviteView = {},
        leaveRoomView = {},
    )
}

private val ada = MatrixUser(userId = UserId("@ada:example.org"), displayName = "Ada")
private val HARBOUR = RoomId("!harbour:example.org")
private val LOUNGE = RoomId("!lounge:example.org")

private fun aLatticeHomeState(inHarbour: Boolean): HomeState {
    val summaries = if (inHarbour) harbourRooms() else homeRooms()
    val voiceChannels = VoiceChannelsState(
        isEnabled = true,
        showSections = false,
        connectedRoomId = null,
        participants = persistentMapOf(
            LOUNGE to persistentListOf(
                aVoiceChannelParticipant("@ben:example.org", "Ben", isSpeaking = true),
                aVoiceChannelParticipant("@mira:example.org", "Mira", isMuted = true),
            ),
        ),
    )
    val collapsed = if (inHarbour) setOf(ChannelCategory.LowPriority) else emptySet()
    val railState = aSpaceRailState(
        selection = if (inHarbour) RailSelection.Space(HARBOUR) else RailSelection.Home,
        home = RailUnread(isUnread = true, count = 3, isMention = true),
        spaces = listOf(
            aRailSpace(id = HARBOUR.value, name = "Harbour", unread = RailUnread(isUnread = true, count = 8, isMention = true)),
            aRailSpace(id = "!bookclub:example.org", name = "Book club", unread = RailUnread(isUnread = true, count = 2, isMention = false)),
            aRailSpace(id = "!workshop:example.org", name = "Workshop"),
            aRailSpace(id = "!stations:example.org", name = "Weather stations", unread = RailUnread(isUnread = true, count = 0, isMention = false)),
        ),
        selectedRoomIds = summaries.map { it.roomId },
        collapsedCategories = collapsed,
    )
    return aHomeState(
        matrixUser = ada,
        roomListState = aRoomListState(
            contentState = aRoomsContentState(
                summaries = summaries.toImmutableList(),
                voiceChannels = voiceChannels,
                channelList = LatticeChannelList(
                    entries = channelListEntries(summaries, showVoiceChannels = true, collapsed = collapsed),
                    isSpace = inHarbour,
                ),
            ),
            railState = railState,
        ),
    )
}

private fun homeRooms(): List<RoomListRoomSummary> = listOf(
    aPerson("@ben:example.org", "Ben", notifications = 2),
    aChannel("!running:example.org", "Running club", notifications = 1, mentions = 1),
    aChannel("!family:example.org", "Family", isFavorite = true),
    aPerson("@mira:example.org", "Mira"),
    aChannel("!flat:example.org", "Flat 4B", messages = 4, notificationMode = RoomNotificationMode.MUTE),
    aPerson("@kofi:example.org", "Kofi"),
    aChannel("!newsletter:example.org", "Street newsletter", isLowPriority = true),
)

private fun harbourRooms(): List<RoomListRoomSummary> = listOf(
    aChannel("!announcements:example.org", "announcements", notifications = 2, mentions = 2),
    aChannel("!general:example.org", "general", notifications = 5),
    aChannel(LOUNGE.value, "Lounge", isVoiceChannel = true, callParticipantIds = listOf(UserId("@ben:example.org"), UserId("@mira:example.org"))),
    aChannel("!stalls:example.org", "stalls"),
    aChannel("!lost:example.org", "lost-and-found", messages = 3, notificationMode = RoomNotificationMode.MUTE),
    aChannel("!offtopic:example.org", "off-topic", notifications = 1, isLowPriority = true),
    aChannel("!quiet:example.org", "Quiet room", isVoiceChannel = true),
    aChannel("!volunteers:example.org", "volunteers"),
)

private fun aPerson(userId: String, name: String, notifications: Long = 0) = aRoomListRoomSummary(
    id = "!dm-${userId.removePrefix("@").substringBefore(':')}:example.org",
    name = name,
    numberOfUnreadMessages = notifications,
    numberOfUnreadNotifications = notifications,
    avatarData = AvatarData(id = userId, name = name, size = AvatarSize.RoomListItem),
    isDirect = true,
    isDm = true,
    latestEvent = LatestEvent.None,
)

private fun aChannel(
    id: String,
    name: String,
    messages: Long = 0,
    notifications: Long = 0,
    mentions: Long = 0,
    notificationMode: RoomNotificationMode? = null,
    isFavorite: Boolean = false,
    isLowPriority: Boolean = false,
    isVoiceChannel: Boolean = false,
    callParticipantIds: List<UserId> = emptyList(),
) = aRoomListRoomSummary(
    id = id,
    name = name,
    numberOfUnreadMessages = maxOf(messages, notifications),
    numberOfUnreadNotifications = notifications,
    numberOfUnreadMentions = mentions,
    notificationMode = notificationMode,
    isFavorite = isFavorite,
    isLowPriority = isLowPriority,
    isVoiceChannel = isVoiceChannel,
    callParticipantIds = callParticipantIds,
    latestEvent = LatestEvent.None,
)
