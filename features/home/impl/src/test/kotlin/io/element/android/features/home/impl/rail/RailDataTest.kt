/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.spacefilters.aSpaceServiceFilter
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.test.room.aRoomSummary
import org.junit.Test

class RailDataTest {
    private val harbour = RoomId("!harbour:example.org")
    private val bookClub = RoomId("!bookclub:example.org")
    private val general = RoomId("!general:example.org")
    private val announcements = RoomId("!announcements:example.org")
    private val readingList = RoomId("!reading:example.org")
    private val shared = RoomId("!shared:example.org")
    private val ben = RoomId("!ben:example.org")
    private val family = RoomId("!family:example.org")

    private val spaces = listOf(
        aSpaceServiceFilter(displayName = "Harbour", roomId = harbour, descendants = listOf(general, announcements, shared)),
        aSpaceServiceFilter(displayName = "Book club", roomId = bookClub, descendants = listOf(readingList, shared)),
    )

    @Test
    fun `rooms in no space are Home's, the others their spaces', in the order of the spaces`() {
        val data = railData(
            topLevelSpaces = spaces,
            rooms = listOf(
                aRoomSummary(roomId = ben, isDirect = true),
                aRoomSummary(roomId = general),
                aRoomSummary(roomId = family),
                aRoomSummary(roomId = readingList),
            ),
        )
        assertThat(data.homeRoomIds).containsExactly(ben, family).inOrder()
        assertThat(data.spaces.map { it.roomId }).containsExactly(harbour, bookClub).inOrder()
        assertThat(data.spaces.map { it.name }).containsExactly("Harbour", "Book club").inOrder()
        assertThat(data.spaceRoomIds[harbour]).containsExactly(general, announcements, shared).inOrder()
        assertThat(data.spaceRoomIds[bookClub]).containsExactly(readingList, shared).inOrder()
    }

    @Test
    fun `a space's badge adds its rooms' notifications, red when one mentions the user, and a shared room counts in both`() {
        val data = railData(
            topLevelSpaces = spaces,
            rooms = listOf(
                aRoomSummary(roomId = general, numUnreadMessages = 5, numUnreadNotifications = 5),
                aRoomSummary(roomId = announcements, numUnreadMessages = 2, numUnreadNotifications = 2, numUnreadMentions = 1),
                aRoomSummary(roomId = shared, numUnreadMessages = 1, numUnreadNotifications = 1),
                aRoomSummary(roomId = readingList),
                aRoomSummary(roomId = ben, isDirect = true, numUnreadMessages = 3, numUnreadNotifications = 3),
            ),
        )
        assertThat(data.spaces[0].unread).isEqualTo(RailUnread(isUnread = true, count = 8, isMention = true))
        assertThat(data.spaces[1].unread).isEqualTo(RailUnread(isUnread = true, count = 1, isMention = false))
        assertThat(data.home).isEqualTo(RailUnread(isUnread = true, count = 3, isMention = false))
    }

    @Test
    fun `nothing new, nothing on the icons`() {
        val data = railData(topLevelSpaces = spaces, rooms = listOf(aRoomSummary(roomId = general), aRoomSummary(roomId = family)))
        assertThat(data.home).isEqualTo(RailUnread.None)
        assertThat(data.spaces.map { it.unread }).containsExactly(RailUnread.None, RailUnread.None)
    }

    @Test
    fun `a muted room adds nothing, even a mention`() {
        val data = railData(
            topLevelSpaces = spaces,
            rooms = listOf(
                aRoomSummary(
                    roomId = general,
                    userDefinedNotificationMode = RoomNotificationMode.MUTE,
                    numUnreadMessages = 4,
                    numUnreadNotifications = 4,
                    numUnreadMentions = 1,
                ),
            ),
        )
        assertThat(data.spaces[0].unread).isEqualTo(RailUnread.None)
    }

    @Test
    fun `a room marked unread lights the icon without a number`() {
        val data = railData(topLevelSpaces = spaces, rooms = listOf(aRoomSummary(roomId = family, isMarkedUnread = true)))
        assertThat(data.home).isEqualTo(RailUnread(isUnread = true, count = 0, isMention = false))
    }

    @Test
    fun `a low-priority room counts its notifications but not its activity alone`() {
        val quiet = railData(topLevelSpaces = spaces, rooms = listOf(aRoomSummary(roomId = general, isLowPriority = true, isMarkedUnread = true)))
        assertThat(quiet.spaces[0].unread).isEqualTo(RailUnread.None)
        val notified = railData(
            topLevelSpaces = spaces,
            rooms = listOf(aRoomSummary(roomId = general, isLowPriority = true, numUnreadMessages = 2, numUnreadNotifications = 2)),
        )
        assertThat(notified.spaces[0].unread).isEqualTo(RailUnread(isUnread = true, count = 2, isMention = false))
    }

    @Test
    fun `an invite counts one, red, and a room the user left nothing`() {
        val data = railData(
            topLevelSpaces = spaces,
            rooms = listOf(
                aRoomSummary(roomId = family, currentUserMembership = CurrentUserMembership.INVITED),
                aRoomSummary(roomId = general, currentUserMembership = CurrentUserMembership.LEFT, numUnreadNotifications = 3),
            ),
        )
        assertThat(data.home).isEqualTo(RailUnread(isUnread = true, count = 1, isMention = true))
        assertThat(data.spaces[0].unread).isEqualTo(RailUnread.None)
    }

    @Test
    fun `without spaces, every room is Home's`() {
        val data = railData(topLevelSpaces = emptyList(), rooms = listOf(aRoomSummary(roomId = general), aRoomSummary(roomId = ben)))
        assertThat(data.spaces).isEmpty()
        assertThat(data.homeRoomIds).containsExactly(general, ben).inOrder()
    }
}
