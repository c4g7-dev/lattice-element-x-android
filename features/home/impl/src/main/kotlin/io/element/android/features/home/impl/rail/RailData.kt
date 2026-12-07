/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.spaces.SpaceServiceFilter
import io.element.android.libraries.matrix.ui.model.getAvatarData
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap

/**
 * Lattice: the rail's spaces and what is new behind each icon, with the rooms each one lists.
 *
 * @property home what is new in Home: the direct messages, the rooms in no space, and the invites outside the spaces.
 * @property spaces the top-level spaces, each with what is new in its rooms and in its subspaces'.
 * @property homeRoomIds the rooms of Home.
 * @property spaceRoomIds the rooms of each space, its subspaces' included, as the space filter of Element X gives them.
 */
data class RailData(
    val home: RailUnread,
    val spaces: ImmutableList<RailSpace>,
    val homeRoomIds: ImmutableList<RoomId>,
    val spaceRoomIds: ImmutableMap<RoomId, ImmutableList<RoomId>>,
)

/**
 * Lattice: puts the rooms the room list knows ([rooms], every room the user is in or invited to, with its unread
 * counts, as the session already has them: nothing more is synced) under the rail's icons. [topLevelSpaces] are the
 * space filters of level 0, each with all its descendants. A room of several spaces counts in each; a room of none is
 * Home's.
 */
fun railData(topLevelSpaces: List<SpaceServiceFilter>, rooms: List<RoomSummary>): RailData {
    val spacesOfRoom = HashMap<RoomId, MutableList<Int>>()
    topLevelSpaces.forEachIndexed { index, filter ->
        filter.descendants.forEach { roomId -> spacesOfRoom.getOrPut(roomId) { mutableListOf() }.add(index) }
    }
    val spaceUnreads = Array(topLevelSpaces.size) { RailUnread.None }
    var home = RailUnread.None
    val homeRoomIds = ArrayList<RoomId>()
    for (room in rooms) {
        val spaces = spacesOfRoom[room.roomId]
        val unread = room.info.railUnread()
        if (spaces == null) {
            homeRoomIds.add(room.roomId)
            if (unread != null) home += unread
        } else if (unread != null) {
            spaces.forEach { index -> spaceUnreads[index] += unread }
        }
    }
    return RailData(
        home = home,
        spaces = topLevelSpaces.mapIndexed { index, filter ->
            RailSpace(
                roomId = filter.spaceRoom.roomId,
                name = filter.spaceRoom.displayName,
                avatarData = filter.spaceRoom.getAvatarData(AvatarSize.LatticeRailSpace),
                unread = spaceUnreads[index],
            )
        }.toImmutableList(),
        homeRoomIds = homeRoomIds.toImmutableList(),
        spaceRoomIds = topLevelSpaces.associate { it.spaceRoom.roomId to it.descendants.toImmutableList() }.toImmutableMap(),
    )
}

/**
 * What one room adds to its icon's badge, null for nothing: as the desktop counts it, a muted room adds nothing, a
 * room adds its notifications (red when one mentions the user), a room marked unread its dot, an invite one, red.
 */
internal fun RoomInfo.railUnread(): RailUnread? {
    return when {
        currentUserMembership == CurrentUserMembership.INVITED -> RailUnread(isUnread = true, count = 1, isMention = true)
        currentUserMembership != CurrentUserMembership.JOINED -> null
        userDefinedNotificationMode == RoomNotificationMode.MUTE -> null
        // As the desktop: a low-priority room's activity alone does not light its space; its notifications do.
        isLowPriority && numUnreadNotifications == 0L && numUnreadMentions == 0L -> null
        numUnreadNotifications > 0 || numUnreadMentions > 0 || isMarkedUnread -> RailUnread(
            isUnread = true,
            count = maxOf(numUnreadNotifications, numUnreadMentions),
            isMention = numUnreadMentions > 0,
        )
        else -> null
    }
}
