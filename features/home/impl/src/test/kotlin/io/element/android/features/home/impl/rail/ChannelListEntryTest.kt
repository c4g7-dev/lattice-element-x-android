/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.model.RoomSummaryDisplayType
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import org.junit.Test

class ChannelListEntryTest {
    private val general = aRoomListRoomSummary(id = "!general:example.org")
    private val lounge = aRoomListRoomSummary(id = "!lounge:example.org", isVoiceChannel = true)
    private val ben = aRoomListRoomSummary(id = "!ben:example.org", isDm = true, isDirect = true)
    private val stalls = aRoomListRoomSummary(id = "!stalls:example.org", numberOfUnreadNotifications = 2)
    private val offTopic = aRoomListRoomSummary(
        id = "!offtopic:example.org",
        isLowPriority = true,
        numberOfUnreadNotifications = 1,
    )
    private val announcements = aRoomListRoomSummary(id = "!announcements:example.org", isFavorite = true)
    private val invite = aRoomListRoomSummary(id = "!fair:example.org", displayType = RoomSummaryDisplayType.INVITE)

    // In the room list's order (recency)
    private val rooms = listOf(general, lounge, ben, stalls, offTopic, announcements, invite)

    @Test
    fun `categories come in the desktop's order, each with its rooms in the list's order, and only when not empty`() {
        val entries = channelListEntries(rooms, showVoiceChannels = true, collapsed = emptySet())
        assertThat(entries.map { it.describe() }).containsExactly(
            "Invites",
            "!fair:example.org",
            "Favourites",
            "!announcements:example.org",
            "People",
            "!ben:example.org",
            "TextChannels",
            "!general:example.org",
            "!stalls:example.org",
            "VoiceChannels",
            "!lounge:example.org",
            "LowPriority",
            "!offtopic:example.org",
        ).inOrder()
    }

    @Test
    fun `each room keeps its index in the room list`() {
        val entries = channelListEntries(rooms, showVoiceChannels = true, collapsed = emptySet())
        val indexes = entries.filterIsInstance<ChannelListEntry.Room>().associate { it.summary.roomId.value to it.index }
        assertThat(indexes["!general:example.org"]).isEqualTo(0)
        assertThat(indexes["!stalls:example.org"]).isEqualTo(3)
        assertThat(indexes["!fair:example.org"]).isEqualTo(6)
    }

    @Test
    fun `without the voice channels of Labs, a call room is a text channel`() {
        val entries = channelListEntries(listOf(general, lounge), showVoiceChannels = false, collapsed = emptySet())
        assertThat(entries.map { it.describe() }).containsExactly("TextChannels", "!general:example.org", "!lounge:example.org").inOrder()
    }

    @Test
    fun `a folded category hides its rooms and says whether something is new in them`() {
        val entries = channelListEntries(
            listOf(general, stalls, offTopic, lounge),
            showVoiceChannels = true,
            collapsed = setOf(ChannelCategory.TextChannels, ChannelCategory.VoiceChannels),
        )
        assertThat(entries.map { it.describe() }).containsExactly(
            "TextChannels",
            "VoiceChannels",
            "LowPriority",
            "!offtopic:example.org",
        ).inOrder()
        val categories = entries.filterIsInstance<ChannelListEntry.Category>().associateBy { it.category }
        assertThat(categories.getValue(ChannelCategory.TextChannels).isCollapsed).isTrue()
        assertThat(categories.getValue(ChannelCategory.TextChannels).hasUnread).isTrue()
        assertThat(categories.getValue(ChannelCategory.VoiceChannels).hasUnread).isFalse()
        assertThat(categories.getValue(ChannelCategory.LowPriority).isCollapsed).isFalse()
    }

    @Test
    fun `keys are stable and distinct`() {
        val entries = channelListEntries(rooms, showVoiceChannels = true, collapsed = emptySet())
        assertThat(entries.map { it.key }.toSet()).hasSize(entries.size)
        assertThat(channelListEntries(rooms.reversed(), showVoiceChannels = true, collapsed = emptySet()).map { it.key }.toSet())
            .isEqualTo(entries.map { it.key }.toSet())
    }

    @Test
    fun `the visible range is given in the room list's indexes, to its end when the list's end shows`() {
        val entries = channelListEntries(rooms, showVoiceChannels = true, collapsed = emptySet())
        // Invites, fair, Favourites, announcements: the rooms 6 and 5
        assertThat(visibleChannelRoomsRange(entries, 0..3, roomCount = rooms.size)).isEqualTo(5..6)
        // Only a category's title
        assertThat(visibleChannelRoomsRange(entries, 0..0, roomCount = rooms.size)).isNull()
        // The end of the list: up to the last room of the room list
        assertThat(visibleChannelRoomsRange(entries, 10..entries.lastIndex, roomCount = rooms.size)).isEqualTo(1..6)
    }

    private fun ChannelListEntry.describe(): String = when (this) {
        is ChannelListEntry.Category -> category.name
        is ChannelListEntry.Room -> summary.roomId.value
    }
}
